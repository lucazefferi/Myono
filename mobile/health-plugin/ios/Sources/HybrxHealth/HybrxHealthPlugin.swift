import Capacitor
import HealthKit
import UIKit
import WebKit

/// Only daily step totals cross the bridge. No write, raw-sample or background API is exported.
@objc(HybrxHealthPlugin)
public class HybrxHealthPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "HybrxHealthPlugin"
    public let jsName = "HybrxHealth"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "status", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readSteps", returnType: CAPPluginReturnPromise)
    ]
    private let store = HKHealthStore()
    private var pending: CAPPluginCall?
    private var queries: [HKQuery] = []
    private var timeout: DispatchWorkItem?

    private func trusted(_ url: URL?) -> Bool {
        guard let url = url, let origin = getConfig().getString("origin"),
              let expected = URL(string: origin) else { return false }
        return url.scheme == "https" && url.host == expected.host &&
            (url.port ?? 443) == (expected.port ?? 443) && url.user == nil && url.password == nil
    }

    /// No other document receives the native bridge; external HTTPS links open in the system browser.
    override public func shouldOverrideLoad(_ action: WKNavigationAction) -> NSNumber? {
        guard let url = action.request.url else { return true }
        if action.targetFrame?.isMainFrame != false { cancelRead("NAVIGATED") }
        if url.scheme == "capacitor", url.host == "localhost", url.path == "/offline.html" { return false }
        if trusted(url) { return false }
        if action.targetFrame?.isMainFrame != false, url.scheme == "https",
           trusted(bridge?.webView?.url) {
            UIApplication.shared.open(url, options: [:], completionHandler: nil)
        }
        return true
    }

    @objc func status(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            call.resolve(["version": 1, "provider": "HEALTHKIT", "available": HKHealthStore.isHealthDataAvailable()])
        }
    }

    @objc func readSteps(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startRead(call) }
    }

    private struct Window {
        let date: String
        let start: Date
        let end: Date
    }

    /// The server supplies absolute daily boundaries; validate bounds again at the native boundary.
    private func windows(_ call: CAPPluginCall) -> [Window]? {
        guard let items = call.getArray("windows", JSObject.self), (1...7).contains(items.count) else { return nil }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let fallback = ISO8601DateFormatter()
        let now = Date()
        var result: [Window] = []
        var dates = Set<String>()
        for item in items {
            guard let date = item["date"] as? String,
                  date.range(of: "^\\d{4}-\\d{2}-\\d{2}$", options: .regularExpression) != nil,
                  dates.insert(date).inserted,
                  let rawStart = item["start"] as? String, let rawEnd = item["end"] as? String,
                  let start = formatter.date(from: rawStart) ?? fallback.date(from: rawStart),
                  let end = formatter.date(from: rawEnd) ?? fallback.date(from: rawEnd),
                  end > start, end.timeIntervalSince(start) <= 26 * 3600,
                  start >= now.addingTimeInterval(-8 * 86400), end <= now.addingTimeInterval(300) else { return nil }
            result.append(Window(date: date, start: start, end: end))
        }
        return result
    }

    private func startRead(_ call: CAPPluginCall) {
        guard trusted(bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
        guard pending == nil else { call.reject("Read already active", "BUSY"); return }
        guard HKHealthStore.isHealthDataAvailable() else { call.reject("Health unavailable", "UNAVAILABLE"); return }
        guard let windows = windows(call), let type = HKQuantityType.quantityType(forIdentifier: .stepCount)
            else { call.reject("Invalid read window", "INVALID"); return }
        pending = call
        let deadline = DispatchWorkItem { [weak self] in self?.cancelRead("TIMEOUT") }
        timeout = deadline
        DispatchQueue.main.asyncAfter(deadline: .now() + 120, execute: deadline)
        store.requestAuthorization(toShare: [], read: [type]) { [weak self] completed, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                // HealthKit intentionally hides read permission status. An empty result is not zero.
                self.readNext(windows, index: 0, type: type, rows: [], call: call)
            }
        }
    }

    /// Seven sequential aggregate queries bound memory and avoid exposing individual samples.
    private func readNext(_ windows: [Window], index: Int, type: HKQuantityType,
                          rows: [JSObject], call: CAPPluginCall) {
        guard pending === call else { return }
        guard trusted(bridge?.webView?.url) else { cancelRead("ORIGIN"); return }
        guard index < windows.count else {
            timeout?.cancel(); timeout = nil; queries.removeAll(); pending = nil
            call.resolve(["version": 1, "provider": "HEALTHKIT", "days": rows])
            return
        }
        let window = windows[index]
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end,
                                                    options: .strictStartDate)
        let query = HKStatisticsQuery(quantityType: type, quantitySamplePredicate: predicate,
                                      options: .cumulativeSum) { [weak self] _, statistics, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                guard error == nil else { self.cancelRead("READ_FAILED"); return }
                var updated = rows
                if let quantity = statistics?.sumQuantity() {
                    let value = quantity.doubleValue(for: .count())
                    guard value.isFinite, value >= 0, value <= 200000 else { self.cancelRead("INVALID"); return }
                    updated.append(["date": window.date, "steps": Int(value.rounded())])
                }
                self.readNext(windows, index: index + 1, type: type, rows: updated, call: call)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    private func cancelRead(_ code: String) {
        timeout?.cancel(); timeout = nil
        queries.forEach { store.stop($0) }; queries.removeAll()
        let call = pending; pending = nil
        call?.reject("Health read stopped", code)
    }
}
