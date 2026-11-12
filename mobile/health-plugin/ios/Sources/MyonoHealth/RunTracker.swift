import CoreLocation
import Foundation

/// Il GPS di un'attivita' che corre, anche a schermo spento e con un'altra app davanti (lotto 5, 15/10).
///
/// Luca: «il gps e il timer delle corse deve funzionare in background anche quando telefono bloccato o altre app
/// avviate come la musica». Una pagina in WKWebView non riceve posizioni quando non e' davanti; questo le segue con la
/// posizione «mentre la usi» e la modalita' in sottofondo `location` (UIBackgroundModes, in prepare.mjs): partito
/// davanti, iOS lo lascia correre dietro con la barra blu in alto. Mai «sempre», mai al lancio dell'app.
///
/// I punti stanno qui, numerati, finche' la pagina non li prende: mai su disco, mai in rete. Una attivita' per volta,
/// con la chiave della pagina; al piu' `mostFixes` punti, e dopo `longest` secondi si spegne da solo.
final class RunTracker: NSObject, CLLocationManagerDelegate {
    static let shared = RunTracker()

    struct Fix {
        let seq: Int
        let t: Double
        let lat: Double
        let lon: Double
        let acc: Double
        let spd: Double?
    }

    static let mostFixes = 50_000
    static let perAnswer = 2_000
    static let longest: TimeInterval = 12 * 3600

    private let manager = CLLocationManager()
    private let lock = NSLock()
    private var fixes: [Fix] = []
    private var seq = 0
    private(set) var key: String?
    private var startedAt = Date()
    private(set) var active = false
    private var giveUp: DispatchWorkItem?
    private var session: AnyObject?

    private override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.distanceFilter = kCLDistanceFilterNone
        manager.activityType = .fitness
        manager.pausesLocationUpdatesAutomatically = false
    }

    static func validKey(_ key: String?) -> Bool {
        guard let key = key else { return false }
        return key.range(of: "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$",
                         options: .regularExpression) != nil
    }

    /// Il permesso gia' dato dalla pagina (il GPS di «pronto»): qui non si chiede niente.
    var allowed: Bool {
        let status = manager.authorizationStatus
        return status == .authorizedWhenInUse || status == .authorizedAlways
    }

    /// Comincia, o riprende dopo una pausa. true se l'attivita' e' nuova: i punti ripartono da 1. Sul thread principale.
    func begin(_ newKey: String) -> Bool {
        lock.lock()
        let fresh = newKey != key
        if fresh {
            fixes.removeAll()
            seq = 0
            key = newKey
            startedAt = Date()
        }
        active = true
        lock.unlock()
        manager.allowsBackgroundLocationUpdates = true
        manager.showsBackgroundLocationIndicator = true
        if #available(iOS 17.0, *) {
            // Da iOS 17 e' questo che tiene viva la posizione «mentre la usi» dietro.
            session = CLBackgroundActivitySession()
        }
        manager.startUpdatingLocation()
        giveUp?.cancel()
        let left = max(60, RunTracker.longest - Date().timeIntervalSince(startedAt))
        let work = DispatchWorkItem { [weak self] in self?.halt() }
        giveUp = work
        DispatchQueue.main.asyncAfter(deadline: .now() + left, execute: work)
        return fresh
    }

    /// PAUSA, STOP, Salva, Elimina. forget butta i punti. Sul thread principale.
    func stop(_ askedKey: String, forget: Bool) {
        lock.lock()
        let mine = askedKey == key
        if mine {
            active = false
            if forget {
                fixes.removeAll()
                key = nil
                seq = 0
            }
        }
        lock.unlock()
        if mine { halt() }
    }

    private func halt() {
        lock.lock()
        active = false
        lock.unlock()
        giveUp?.cancel()
        giveUp = nil
        manager.stopUpdatingLocation()
        manager.allowsBackgroundLocationUpdates = false
        if #available(iOS 17.0, *) {
            (session as? CLBackgroundActivitySession)?.invalidate()
        }
        session = nil
    }

    func following(_ askedKey: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        return active && askedKey == key
    }

    /// I punti dopo `after`, al piu' `perAnswer`; more se ce ne sono altri.
    func after(_ askedKey: String, _ after: Int) -> ([Fix], Bool) {
        lock.lock(); defer { lock.unlock() }
        guard askedKey == key else { return ([], false) }
        let newer = fixes.filter { $0.seq > after }
        return (Array(newer.prefix(RunTracker.perAnswer)), newer.count > RunTracker.perAnswer)
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        lock.lock(); defer { lock.unlock() }
        guard active else { return }
        for location in locations where location.horizontalAccuracy >= 0 {
            if fixes.count >= RunTracker.mostFixes { break }
            seq += 1
            fixes.append(Fix(seq: seq, t: location.timestamp.timeIntervalSince1970 * 1000,
                             lat: location.coordinate.latitude, lon: location.coordinate.longitude,
                             acc: location.horizontalAccuracy, spd: location.speed >= 0 ? location.speed : nil))
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        // Un punto mancato (una galleria): il prossimo arriva da solo, e la pagina conta il buco come sempre.
    }
}
