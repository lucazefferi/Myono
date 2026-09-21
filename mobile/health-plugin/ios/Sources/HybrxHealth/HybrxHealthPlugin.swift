import Capacitor
import HealthKit
import UIKit
import WebKit

/// Foreground summaries only. No write, route, raw-sample or background API crosses the bridge.
@objc(HybrxHealthPlugin)
public class HybrxHealthPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "HybrxHealthPlugin"
    public let jsName = "HybrxHealth"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "status", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readSteps", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readWorkouts", returnType: CAPPluginReturnPromise)
    ]
    private let store = HKHealthStore()
    private var pending: CAPPluginCall?
    private var queries: [HKQuery] = []
    private var timeout: DispatchWorkItem?
    private weak var consentAlert: UIAlertController?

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
        DispatchQueue.main.async { self.startStepRead(call) }
    }

    @objc func readWorkouts(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startWorkoutRead(call) }
    }

    private struct Window {
        let date: String
        let start: Date
        let end: Date
    }

    private struct WorkoutWindow {
        let start: Date
        let end: Date
    }

    private func parseDate(_ value: String) -> Date? {
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fractional.date(from: value) ?? ISO8601DateFormatter().date(from: value)
    }

    /// The server supplies absolute daily boundaries; validate bounds again at the native boundary.
    private func windows(_ call: CAPPluginCall) -> [Window]? {
        guard let items = call.getArray("windows", JSObject.self), (1...7).contains(items.count) else { return nil }
        let now = Date()
        var result: [Window] = []
        var dates = Set<String>()
        for item in items {
            guard let date = item["date"] as? String,
                  date.range(of: "^\\d{4}-\\d{2}-\\d{2}$", options: .regularExpression) != nil,
                  dates.insert(date).inserted,
                  let rawStart = item["start"] as? String, let rawEnd = item["end"] as? String,
                  let start = parseDate(rawStart), let end = parseDate(rawEnd),
                  end > start, end.timeIntervalSince(start) <= 26 * 3600,
                  start >= now.addingTimeInterval(-8 * 86400), end <= now.addingTimeInterval(300) else { return nil }
            result.append(Window(date: date, start: start, end: end))
        }
        return result
    }

    private func workoutWindow(_ call: CAPPluginCall) -> WorkoutWindow? {
        guard let item = call.getObject("window"),
              let rawStart = item["start"] as? String, let rawEnd = item["end"] as? String,
              let start = parseDate(rawStart), let end = parseDate(rawEnd) else { return nil }
        let now = Date()
        guard end > start, end.timeIntervalSince(start) <= 31 * 86400,
              start >= now.addingTimeInterval(-31 * 86400), end <= now.addingTimeInterval(300) else { return nil }
        return WorkoutWindow(start: start, end: end)
    }

    private func begin(_ call: CAPPluginCall, message: String,
                       confirmed: @escaping () -> Void) -> Bool {
        guard trusted(bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return false }
        guard pending == nil else { call.reject("Read already active", "BUSY"); return false }
        guard HKHealthStore.isHealthDataAvailable() else { call.reject("Health unavailable", "UNAVAILABLE"); return false }
        guard let presenter = bridge?.viewController else { call.reject("Health unavailable", "UNAVAILABLE"); return false }
        pending = call
        let deadline = DispatchWorkItem { [weak self] in self?.cancelRead("TIMEOUT") }
        timeout = deadline
        DispatchQueue.main.asyncAfter(deadline: .now() + 180, execute: deadline)
        let alert = UIAlertController(title: "Conferma accesso ai dati salute",
                                      message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Annulla", style: .cancel) { [weak self] _ in
            self?.consentAlert = nil
            self?.cancelRead("CONSENT")
        })
        alert.addAction(UIAlertAction(title: "Continua", style: .default) { [weak self] _ in
            guard let self = self, self.pending === call,
                  self.trusted(self.bridge?.webView?.url) else {
                self?.cancelRead("ORIGIN"); return
            }
            self.consentAlert = nil
            confirmed()
        })
        consentAlert = alert
        presenter.present(alert, animated: true)
        return true
    }

    private func startStepRead(_ call: CAPPluginCall) {
        guard let plan = windows(call), let type = HKQuantityType.quantityType(forIdentifier: .stepCount)
            else { call.reject("Invalid read window", "INVALID"); return }
        // La chiusura passa per nome e non in coda: dentro alla condizione di un `guard` una
        // trailing closure non si puo' scrivere, perche' la graffa che apre il blocco e quella che
        // apre l'`else` sono la stessa cosa per il parser. Scritta in coda, questo file non
        // compilava affatto - "missing argument for parameter 'confirmed'", "cannot find 'weak' in
        // scope" - e l'unico posto dove si vedeva era il job iOS della CI.
        guard begin(call,
                    message: "Hybrx leggerà ora i passi degli ultimi 7 giorni e li invierà al tuo account. Nessuna lettura avviene in background.",
                    confirmed: { [weak self] in
            self?.store.requestAuthorization(toShare: [], read: [type]) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    // HealthKit intentionally hides read permission status. An empty result is not zero.
                    self.readNext(plan, index: 0, type: type, rows: [], call: call)
                }
            }
        }) else { return }
    }

    /// Seven sequential aggregate queries bound memory and avoid exposing individual samples.
    private func readNext(_ windows: [Window], index: Int, type: HKQuantityType,
                          rows: [JSObject], call: CAPPluginCall) {
        guard pending === call else { return }
        guard trusted(bridge?.webView?.url) else { cancelRead("ORIGIN"); return }
        guard index < windows.count else {
            finish(call, ["version": 1, "provider": "HEALTHKIT", "days": rows])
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

    private func workoutTypes() -> Set<HKObjectType> {
        var result: Set<HKObjectType> = [HKObjectType.workoutType()]
        let identifiers: [HKQuantityTypeIdentifier] = [.activeEnergyBurned, .heartRate,
            .distanceWalkingRunning, .distanceCycling, .distanceSwimming, .stepCount,
            .swimmingStrokeCount]
        for identifier in identifiers {
            if let type = HKQuantityType.quantityType(forIdentifier: identifier) { result.insert(type) }
        }
        if #available(iOS 16.0, *),
           let type = HKQuantityType.quantityType(forIdentifier: .runningPower) { result.insert(type) }
        if #available(iOS 17.0, *) {
            if let type = HKQuantityType.quantityType(forIdentifier: .cyclingPower) { result.insert(type) }
            if let type = HKQuantityType.quantityType(forIdentifier: .cyclingCadence) { result.insert(type) }
        }
        return result
    }

    private func startWorkoutRead(_ call: CAPPluginCall) {
        guard let window = workoutWindow(call) else { call.reject("Invalid read window", "INVALID"); return }
        // Per nome, come sopra.
        guard begin(call,
                    message: "Hybrx leggerà ora i riepiloghi degli allenamenti degli ultimi 30 giorni e li invierà al tuo account. Nessuna lettura avviene in background.",
                    confirmed: { [weak self] in
            guard let self = self else { return }
            self.store.requestAuthorization(toShare: [], read: self.workoutTypes()) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    self.queryWorkouts(window, call: call)
                }
            }
        }) else { return }
    }

    private func queryWorkouts(_ window: WorkoutWindow, call: CAPPluginCall) {
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end,
                                                    options: .strictStartDate)
        let order = NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: false)
        let query = HKSampleQuery(sampleType: HKObjectType.workoutType(), predicate: predicate,
                                  limit: 501, sortDescriptors: [order]) { [weak self] _, samples, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                guard error == nil else { self.cancelRead("READ_FAILED"); return }
                let all = samples as? [HKWorkout] ?? []
                let considered = all.prefix(500)
                let workouts = considered.compactMap {
                    self.workoutRow($0, inside: window)
                }
                // Cominciate dentro la finestra ma non ancora finite: si contano e non si
                // importano, come su Android. Il predicato e' .strictStartDate, quindi l'inizio e'
                // gia' dentro per costruzione e resta da guardare solo la fine.
                let unfinished = considered.filter { $0.endDate > window.end }.count
                self.finish(call, ["version": 1, "provider": "HEALTHKIT",
                                   "workouts": workouts, "truncated": all.count > 500,
                                   "skipped": unfinished])
            }
        }
        queries.append(query)
        store.execute(query)
    }

    private func workoutRow(_ workout: HKWorkout, inside window: WorkoutWindow) -> JSObject? {
        let elapsed = workout.endDate.timeIntervalSince(workout.startDate)
        guard workout.startDate >= window.start, workout.endDate <= window.end,
              elapsed >= 1, elapsed <= 7 * 86400 else { return nil }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        var row: JSObject = [
            "externalId": workout.uuid.uuidString,
            "startTime": formatter.string(from: workout.startDate),
            "endTime": formatter.string(from: workout.endDate),
            "sportType": sport(workout.workoutActivityType)
        ]
        if let title = workout.metadata?[HKMetadataKeyWorkoutBrandName] as? String, !title.isEmpty {
            row["title"] = String(title.prefix(120))
        }
        let bundle = workout.sourceRevision.source.bundleIdentifier
        if bundle.range(of: "^[A-Za-z0-9._-]{1,200}$", options: .regularExpression) != nil {
            row["originalAppId"] = bundle
        }
        let moving = Int(workout.duration.rounded())
        if moving >= 1, moving <= Int(elapsed.rounded(.down)) { row["movingTimeSeconds"] = moving }
        if let distance = workout.totalDistance?.doubleValue(for: .meter()),
           distance.isFinite, distance > 0, distance <= 1_000_000 { row["distanceMeters"] = distance }
        if let calories = workout.totalEnergyBurned?.doubleValue(for: .kilocalorie()),
           calories.isFinite, calories >= 1, calories <= 50_000 { row["calories"] = Int(calories.rounded()) }

        if #available(iOS 16.0, *) {
            if let heart = HKQuantityType.quantityType(forIdentifier: .heartRate),
               let statistics = workout.statistics(for: heart) {
                let unit = HKUnit.count().unitDivided(by: .minute())
                if let value = boundedInt(statistics.averageQuantity()?.doubleValue(for: unit), 20, 300) {
                    row["averageHeartRate"] = value
                }
                if let value = boundedInt(statistics.maximumQuantity()?.doubleValue(for: unit), 20, 300) {
                    row["maxHeartRate"] = value
                }
            }
            if let type = powerType(workout.workoutActivityType),
               let statistics = workout.statistics(for: type) {
                if let value = boundedInt(statistics.averageQuantity()?.doubleValue(for: .watt()), 1, 5000) {
                    row["averagePowerWatts"] = value
                }
                if let value = boundedInt(statistics.maximumQuantity()?.doubleValue(for: .watt()), 1, 5000) {
                    row["maxPowerWatts"] = value
                }
            }
            if let cadence = cadence(workout), cadence.isFinite, cadence > 0, cadence <= 500 {
                row["averageCadenceSpm"] = cadence
            }
        }
        if let elevation = workout.metadata?[HKMetadataKeyElevationAscended] as? HKQuantity {
            let value = elevation.doubleValue(for: .meter())
            if value.isFinite, value >= 0, value <= 100_000 { row["elevationGainMeters"] = value }
        }
        return row
    }

    private func boundedInt(_ value: Double?, _ minimum: Double, _ maximum: Double) -> Int? {
        guard let value = value, value.isFinite, value >= minimum, value <= maximum else { return nil }
        return Int(value.rounded())
    }

    private func powerType(_ activity: HKWorkoutActivityType) -> HKQuantityType? {
        if activity == .running, #available(iOS 16.0, *) {
            return HKQuantityType.quantityType(forIdentifier: .runningPower)
        }
        if activity == .cycling, #available(iOS 17.0, *) {
            return HKQuantityType.quantityType(forIdentifier: .cyclingPower)
        }
        return nil
    }

    @available(iOS 16.0, *)
    private func cadence(_ workout: HKWorkout) -> Double? {
        let minutes = workout.duration / 60
        guard minutes > 0 else { return nil }
        if workout.workoutActivityType == .cycling, #available(iOS 17.0, *),
           let type = HKQuantityType.quantityType(forIdentifier: .cyclingCadence) {
            return workout.statistics(for: type)?.averageQuantity()?.doubleValue(
                for: HKUnit.count().unitDivided(by: .minute()))
        }
        let identifier: HKQuantityTypeIdentifier
        switch workout.workoutActivityType {
        case .running, .walking, .hiking: identifier = .stepCount
        case .swimming: identifier = .swimmingStrokeCount
        default: return nil
        }
        guard let type = HKQuantityType.quantityType(forIdentifier: identifier),
              let count = workout.statistics(for: type)?.sumQuantity()?.doubleValue(for: .count())
            else { return nil }
        return count / minutes
    }

    private func sport(_ activity: HKWorkoutActivityType) -> String {
        switch activity {
        case .running: return "RUNNING"
        case .cycling: return "CYCLING"
        case .swimming: return "SWIMMING"
        case .walking: return "WALKING"
        case .hiking: return "HIKING"
        case .traditionalStrengthTraining, .functionalStrengthTraining, .coreTraining,
             .crossTraining, .highIntensityIntervalTraining: return "STRENGTH"
        default: return "TRAINING"
        }
    }

    private func finish(_ call: CAPPluginCall, _ result: JSObject) {
        guard pending === call else { return }
        guard trusted(bridge?.webView?.url) else { cancelRead("ORIGIN"); return }
        timeout?.cancel(); timeout = nil
        queries.removeAll(); pending = nil
        call.resolve(result)
    }

    private func cancelRead(_ code: String) {
        timeout?.cancel(); timeout = nil
        let alert = consentAlert; consentAlert = nil
        alert?.dismiss(animated: false)
        queries.forEach { store.stop($0) }; queries.removeAll()
        let call = pending; pending = nil
        call?.reject("Health read stopped", code)
    }
}
