import AVFoundation
import Capacitor
import CoreImage
import CoreLocation
import HealthKit
import Photos
import UIKit
import UserNotifications
import WebKit

/// Foreground summaries, and since 05/12 the heart rate of a workout averaged over a few seconds (`readHeartRate`); since
/// 13/12 every series the watch recorded, averaged the same way (`readWorkoutSeries`). A workout's route is read on the
/// device for its altitude and distance only: no coordinate, raw sample or write crosses the bridge, nor the name of the
/// app that recorded a workout: only a brand from a closed list (`brandOf`). The one thing that runs in the background is
/// the GPS of a run the athlete started (lotto 5, 15/10: RunTracker), and its points go to the run page only - never to the network from here.
@objc(MyonoHealthPlugin)
public class MyonoHealthPlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "MyonoHealthPlugin"
    public let jsName = "MyonoHealth"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "status", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readSteps", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readSleep", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readEnergy", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readWorkouts", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readHeartRate", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readWorkoutSeries", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "readHeartDays", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "requestWorkoutAccess", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "openHealthSettings", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "keepScreenOn", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "haptic", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "shareImage", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "shareVideo", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "videoChunk", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "composeVideo", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "notificationStatus", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "enableNotifications", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "clearNotifications", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "startRunTracking", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "stopRunTracking", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "runFixes", returnType: CAPPluginReturnPromise)
    ]
    private let store = HKHealthStore()
    private var pending: CAPPluginCall?
    private var queries: [HKQuery] = []
    private var timeout: DispatchWorkItem?
    /// Il video della cartolina in arrivo dalla pagina, a pezzi (videoChunk): il suo nome, il file e quanto e' arrivato.
    /// Solo su videoQueue, che fa una cosa alla volta.
    private var incoming: (id: String, file: URL, size: Int)?
    private let videoQueue = DispatchQueue(label: "app.myono.video")

    private func trusted(_ url: URL?) -> Bool {
        guard let url = url, let origin = getConfig().getString("origin"),
              let expected = URL(string: origin) else { return false }
        return url.scheme == "https" && url.host == expected.host &&
            (url.port ?? 443) == (expected.port ?? 443) && url.user == nil && url.password == nil
    }

    /// Cloudflare's check, the one frame our pages carry (the server's CSP names the same host in frame-src).
    private func isTheCheck(_ url: URL) -> Bool {
        return url.scheme == "https" && url.host == "challenges.cloudflare.com" && (url.port ?? 443) == 443 &&
            url.user == nil && url.password == nil
    }

    /// No other document receives the native bridge; external HTTPS links open in the system browser,
    /// and mailto: in the mail app - it was swallowed with no message, and it is the channel the
    /// privacy notice gives for exercising the GDPR rights (scan S-033).
    /// iOS asks here for frames too, Android only for the page: with every frame refused, Cloudflare's check never
    /// drew in the iPhone app and the sign-up left with no token (02/01). Its frame passes, inside a page, never as one.
    override public func shouldOverrideLoad(_ action: WKNavigationAction) -> NSNumber? {
        guard let url = action.request.url else { return true }
        if action.targetFrame?.isMainFrame != false {
            cancelRead("NAVIGATED")
            // Lo schermo acceso e' della pagina della corsa: lasciandola, si spegne come sempre.
            DispatchQueue.main.async { UIApplication.shared.isIdleTimerDisabled = false }
        }
        if url.scheme == "capacitor", url.host == "localhost", url.path == "/offline.html" { return false }
        if trusted(url) { return false }
        if action.targetFrame?.isMainFrame == false, isTheCheck(url) || url.scheme == "about" { return false }
        if action.targetFrame?.isMainFrame != false, url.scheme == "https" || url.scheme == "mailto",
           trusted(bridge?.webView?.url) {
            UIApplication.shared.open(url, options: [:], completionHandler: nil)
        }
        return true
    }

    /// Lo schermo acceso mentre si corre (lotto 1 dei moduli in esecuzione, 10/10): WKWebView ha il Wake Lock solo da
    /// iOS 18.4, e a schermo spento la pagina si ferma con il suo GPS. Solo il timer dello spegnimento: nessun permesso,
    /// niente in secondo piano, nessuna posizione passa da qui.
    @objc func keepScreenOn(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            UIApplication.shared.isIdleTimerDisabled = call.getBool("on") ?? false
            call.resolve()
        }
    }

    /// Una vibrazione della corsa dal vivo (lotto 1b, 10/10): una a PAUSA, due a RIPRENDI, tre al bersaglio, con il
    /// telefono in tasca. WKWebView non ha navigator.vibrate. Lo stile viene da un elenco chiuso: dalla pagina non arriva
    /// mai una durata ne' un ritmo, e niente vibra per una pagina che non e' la nostra.
    /// E "tap" (02/11), il tic leggero di ogni tocco e di una tessera scelta col dito: nell'app passava dal trucco
    /// dell'interruttore del browser, che in WKWebView non vibra (Luca: «implementa tutte le vibrazioni nelle app [...]
    /// ora non va»).
    @objc func haptic(_ call: CAPPluginCall) {
        let times: Int
        switch call.getString("style") {
        case "tap": times = 0
        case "pause": times = 1
        case "resume": times = 2
        case "target": times = 3
        default: call.reject("Unknown style", "STYLE"); return
        }
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            if times == 0 {
                // .medium dal 06/11 (Luca: «È possibile rendere anche un po' più intensa la vibrazione?»): .light si
                // sentiva appena.
                let tick = UIImpactFeedbackGenerator(style: .medium)
                tick.impactOccurred()
                call.resolve()
                return
            }
            let generator = UIImpactFeedbackGenerator(style: times == 1 ? .heavy : .medium)
            generator.prepare()
            for beat in 0..<times {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.18 * Double(beat)) { generator.impactOccurred() }
            }
            call.resolve()
        }
    }

    // MARK: - Le notifiche dei messaggi del coach (27/11)

    /// Chi aspetta il codice di Apple dopo la registrazione; uno alla volta.
    private var pushCall: CAPPluginCall?
    private var pushObservers: [NSObjectProtocol] = []

    /// Le notifiche passano da qui: in primo piano, e il tocco.
    /// No scroll indicator on the page (14/12, Davide: «La barra laterale dello scorrimento deve sparire ovunque»).
    override public func load() {
        bridge?.notificationRouter.pushNotificationHandler = self
        DispatchQueue.main.async {
            self.bridge?.webView?.scrollView.showsVerticalScrollIndicator = false
            self.bridge?.webView?.scrollView.showsHorizontalScrollIndicator = false
        }
    }

    /// Lo stato del permesso delle notifiche: concesso, negato, o mai chiesto. Solo la pagina fidata.
    @objc func notificationStatus(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            UNUserNotificationCenter.current().getNotificationSettings { settings in
                let state: String
                switch settings.authorizationStatus {
                case .authorized, .provisional, .ephemeral: state = "granted"
                case .denied: state = "denied"
                default: state = "prompt"
                }
                call.resolve(["version": 1, "state": state])
            }
        }
    }

    /// Chiede il permesso (iOS lo mostra solo la prima volta), registra il telefono presso Apple e restituisce il codice in
    /// esadecimale, che la pagina manda al server con la sessione. Negato: DENIED. Il codice non resta nell'app.
    @objc func enableNotifications(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            guard self.pushCall == nil else { call.reject("Already asking", "BUSY"); return }
            // Preso subito, prima della domanda del permesso: preso dopo, due chiamate ravvicinate passavano tutte e due, e la
            // prima promessa restava appesa (revisione del 28/11).
            self.pushCall = call
            UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { granted, _ in
                DispatchQueue.main.async {
                    guard granted else { self.finishPush(nil, "DENIED"); return }
                    let center = NotificationCenter.default
                    self.pushObservers = [
                        center.addObserver(forName: .capacitorDidRegisterForRemoteNotifications, object: nil, queue: .main) {
                            note in
                            guard let data = note.object as? Data else { self.finishPush(nil, "FAILED"); return }
                            self.finishPush(data.map { String(format: "%02x", $0) }.joined(), nil)
                        },
                        center.addObserver(forName: .capacitorDidFailToRegisterForRemoteNotifications, object: nil,
                                           queue: .main) { _ in self.finishPush(nil, "FAILED") }
                    ]
                    // Senza risposta da Apple entro dieci secondi (niente rete, un'app senza il permesso nella firma).
                    DispatchQueue.main.asyncAfter(deadline: .now() + 10) {
                        if self.pushCall === call { self.finishPush(nil, "TIMEOUT") }
                    }
                    UIApplication.shared.registerForRemoteNotifications()
                }
            }
        }
    }

    private func finishPush(_ token: String?, _ failure: String?) {
        guard let call = pushCall else { return }
        pushCall = nil
        pushObservers.forEach { NotificationCenter.default.removeObserver($0) }
        pushObservers = []
        if let token = token {
            call.resolve(["version": 1, "platform": "APNS", "token": token])
        } else {
            call.reject("Not registered", failure ?? "FAILED")
        }
    }

    /// Clears Myono's notifications when the chat is open, only with the app active: a reply swapped into the page
    /// after Home cleared its own notification as it arrived (09/12).
    @objc func clearNotifications(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            if UIApplication.shared.applicationState == .active {
                UNUserNotificationCenter.current().removeAllDeliveredNotifications()
                UIApplication.shared.applicationIconBadgeNumber = 0
            }
            call.resolve()
        }
    }

    /// Whether the chat is on screen, where the notification stays quiet. Only with the app active: in the app switcher
    /// or on the way to Home an empty answer left the reply's notification nowhere (09/12).
    private func chatOnScreen() -> Bool {
        guard UIApplication.shared.applicationState == .active else { return false }
        guard let url = bridge?.webView?.url, trusted(url) else { return false }
        return url.path == "/chat" || url.path.hasPrefix("/chat/")
    }

    /// La cartolina di un allenamento nelle Foto o nel foglio di condivisione (27/11, Davide: «ancora non fa salvare né
    /// condividere storie dalla versione app mobile»). La pagina passava da navigator.share di WKWebView, che dopo la
    /// composizione della cartolina non aveva piu' il tocco e rifiutava in silenzio. Qui: solo la pagina fidata, solo un
    /// JPEG (i primi byte), al piu' 12 MB e 4096 punti per lato. «save» lo aggiunge alle Foto con il permesso di sola
    /// aggiunta (NSPhotoLibraryAddUsageDescription: la libreria non si legge mai); «share» apre il foglio di iOS. Il file
    /// non resta da nessuna parte nell'app.
    @objc func shareImage(_ call: CAPPluginCall) {
        let mode = call.getString("mode") ?? ""
        guard mode == "save" || mode == "share" else { call.reject("Unknown mode", "MODE"); return }
        DispatchQueue.main.async {
            // Prima chi chiede, poi l'immagine: una pagina che non e' la nostra non fa decodificare niente.
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            guard let text = call.getString("data"), text.utf8.count <= 16_000_000,
                  let data = Data(base64Encoded: text), data.count <= 12_000_000,
                  data.starts(with: [0xFF, 0xD8, 0xFF]),
                  let image = UIImage(data: data),
                  image.size.width * image.scale <= 4096, image.size.height * image.scale <= 4096 else {
                call.reject("Not a picture", "IMAGE")
                return
            }
            if mode == "save" {
                PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
                    guard status == .authorized || status == .limited else {
                        call.reject("Photos not allowed", "DENIED")
                        return
                    }
                    PHPhotoLibrary.shared().performChanges({
                        PHAssetChangeRequest.creationRequestForAsset(from: image)
                    }, completionHandler: { done, _ in
                        if done { call.resolve(["done": true]) } else { call.reject("Not saved", "FAILED") }
                    })
                }
                return
            }
            guard let host = self.bridge?.viewController, let view = self.bridge?.webView else {
                call.reject("No screen", "FAILED")
                return
            }
            let sheet = UIActivityViewController(activityItems: [image], applicationActivities: nil)
            // Su iPad il foglio e' un fumetto, e senza un punto da cui parte iOS chiude l'app.
            sheet.popoverPresentationController?.sourceView = view
            sheet.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.midX, y: view.bounds.maxY - 80,
                                                                      width: 1, height: 1)
            sheet.completionWithItemsHandler = { _, completed, _, _ in call.resolve(["done": completed]) }
            (host.presentedViewController ?? host).present(sheet, animated: true)
        }
    }

    /// La cartolina con un video sotto (05/12, Luca: «basta mettere video sullo sfondo anziché foto»), come shareImage: solo la
    /// pagina fidata, solo un MP4 (i byte «ftyp» dopo i primi quattro: WKWebView registra in MP4), al piu' 40 MB. Il video
    /// passa da un file temporaneo dell'app, perche' le Foto e il foglio di iOS prendono un file e non dei byte, e il file
    /// si cancella appena le Foto l'hanno copiato o il foglio si e' chiuso: nell'app non resta niente. La decodifica e la
    /// scrittura (fino a 40 MB) fuori dal thread principale; e all'inizio si portano via i file di una volta che l'app ha
    /// chiuso a meta'.
    @objc func shareVideo(_ call: CAPPluginCall) {
        let mode = call.getString("mode") ?? ""
        guard mode == "save" || mode == "share" else { call.reject("Unknown mode", "MODE"); return }
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            DispatchQueue.global(qos: .userInitiated).async {
                let folder = FileManager.default.temporaryDirectory
                let old = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
                for stale in old where stale.lastPathComponent.hasPrefix("myono-") && stale.pathExtension == "mp4" {
                    _ = try? FileManager.default.removeItem(at: stale)
                }
                guard let text = call.getString("data"), text.utf8.count <= 56_000_000,
                      let data = Data(base64Encoded: text), data.count <= 40_000_000, data.count > 12,
                      data.subdata(in: 4..<8) == Data("ftyp".utf8) else {
                    call.reject("Not a video", "VIDEO")
                    return
                }
                let file = folder.appendingPathComponent("myono-\(UUID().uuidString).mp4")
                do {
                    try data.write(to: file, options: .atomic)
                } catch {
                    call.reject("Not saved", "FAILED")
                    return
                }
                DispatchQueue.main.async { self.handOver(file, mode, call) }
            }
        }
    }

    /// Il file del video alle Foto o al foglio di iOS, e poi via.
    private func handOver(_ file: URL, _ mode: String, _ call: CAPPluginCall) {
        let forget: () -> Void = { _ = try? FileManager.default.removeItem(at: file) }
        if mode == "save" {
            PHPhotoLibrary.requestAuthorization(for: .addOnly) { status in
                guard status == .authorized || status == .limited else {
                    forget()
                    call.reject("Photos not allowed", "DENIED")
                    return
                }
                PHPhotoLibrary.shared().performChanges({
                    _ = PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: file)
                }, completionHandler: { done, _ in
                    forget()
                    if done { call.resolve(["done": true]) } else { call.reject("Not saved", "FAILED") }
                })
            }
            return
        }
        guard let host = self.bridge?.viewController, let view = self.bridge?.webView else {
            forget()
            call.reject("No screen", "FAILED")
            return
        }
        let sheet = UIActivityViewController(activityItems: [file], applicationActivities: nil)
        sheet.popoverPresentationController?.sourceView = view
        sheet.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.midX, y: view.bounds.maxY - 80,
                                                                  width: 1, height: 1)
        // Un'estensione annullata richiama il foglio con activityType e completed falso, e il foglio resta aperto per
        // un'altra scelta: il file serve ancora. Si cancella quando il foglio si chiude davvero.
        sheet.completionWithItemsHandler = { activity, completed, _, _ in
            guard completed || activity == nil else { return }
            forget()
            call.resolve(["done": completed])
        }
        (host.presentedViewController ?? host).present(sheet, animated: true)
    }

    /// Il video scelto per la cartolina, dalla pagina al telefono a pezzi (05/12, Luca: «Fa pena come fps»; scelto «Montaggio
    /// sul telefono»). Il ponte porta testo: un pezzo e' base64, al piu' 8 MB, e arriva in ordine - offset e' quanto e' gia'
    /// arrivato, e 0 comincia un video nuovo, buttando quello di prima. Il nome e' un UUID, il totale al piu' un gigabyte. Il
    /// file sta nella cartella temporanea dell'app solo fino al montaggio (composeVideo), che lo cancella comunque vada.
    @objc func videoChunk(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            self.videoQueue.async {
                guard let id = call.getString("id"), UUID(uuidString: id) != nil,
                      let offset = call.getInt("offset"), offset >= 0,
                      let text = call.getString("data"), text.utf8.count <= 12_000_000,
                      let data = Data(base64Encoded: text), !data.isEmpty, data.count <= 8_400_000 else {
                    call.reject("Not a piece of video", "VIDEO")
                    return
                }
                let manager = FileManager.default
                if offset == 0 {
                    if let old = self.incoming { _ = try? manager.removeItem(at: old.file) }
                    self.incoming = nil
                    let folder = manager.temporaryDirectory
                    let left = (try? manager.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
                    for stale in left where stale.lastPathComponent.hasPrefix("myono-") {
                        _ = try? manager.removeItem(at: stale)
                    }
                    let file = folder.appendingPathComponent("myono-source-\(id).mov")
                    guard manager.createFile(atPath: file.path, contents: nil) else {
                        call.reject("Not saved", "FAILED")
                        return
                    }
                    self.incoming = (id, file, 0)
                }
                guard let current = self.incoming, current.id == id, current.size == offset,
                      current.size + data.count <= 1_000_000_000 else {
                    call.reject("Out of order", "VIDEO")
                    return
                }
                do {
                    let handle = try FileHandle(forWritingTo: current.file)
                    defer { try? handle.close() }
                    try handle.seekToEnd()
                    try handle.write(contentsOf: data)
                } catch {
                    call.reject("Not saved", "FAILED")
                    return
                }
                self.incoming = (id, current.file, current.size + data.count)
                call.resolve(["received": current.size + data.count])
            }
        }
    }

    /// Il montaggio: il video arrivato com'e' - i suoi fotogrammi, la sua qualita', il suo audio, al piu' `seconds` secondi -
    /// sulla cartolina da 1080 per 1920, nel rettangolo x, y, w, h (in punti della cartolina, dall'angolo in alto a sinistra),
    /// sul colore `background` dove non arriva, e sopra `overlay`, la cartolina senza il video in PNG. Lo fa AVFoundation con
    /// l'hardware, in H.264 e nei colori normali (un video HDR dell'iPhone si riporta ai colori di tutti, come lo mostrano le
    /// storie). Poi «save» o «share» come shareVideo, e il video di partenza si cancella comunque vada.
    @objc func composeVideo(_ call: CAPPluginCall) {
        let mode = call.getString("mode") ?? ""
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            self.videoQueue.async {
                let arrived = self.incoming
                self.incoming = nil
                let forgetSource: () -> Void = {
                    if let arrived = arrived { _ = try? FileManager.default.removeItem(at: arrived.file) }
                }
                guard mode == "save" || mode == "share" else {
                    forgetSource()
                    call.reject("Unknown mode", "MODE")
                    return
                }
                guard let source = arrived, source.id == call.getString("id"), source.size > 0 else {
                    forgetSource()
                    call.reject("No video", "VIDEO")
                    return
                }
                guard let text = call.getString("overlay"), text.utf8.count <= 16_000_000,
                      let png = Data(base64Encoded: text), png.starts(with: [0x89, 0x50, 0x4E, 0x47]),
                      let picture = UIImage(data: png)?.cgImage, picture.width == 1080, picture.height == 1920,
                      let place = Self.place(call), let background = Self.colour(call.getString("background")) else {
                    forgetSource()
                    call.reject("Not a card", "IMAGE")
                    return
                }
                let seconds = min(max(call.getDouble("seconds") ?? 15, 1), 60)
                guard AVURLAsset(url: source.file).tracks(withMediaType: .video).first != nil else {
                    forgetSource()
                    call.reject("Not a video", "VIDEO")
                    return
                }
                Self.compose(source.file, CIImage(cgImage: picture), place, background, seconds) { out in
                    forgetSource()
                    guard let out = out else {
                        call.reject("Not composed", "FAILED")
                        return
                    }
                    DispatchQueue.main.async { self.handOver(out, mode, call) }
                }
            }
        }
    }

    /// Il rettangolo del video sulla cartolina, in punti della cartolina; nell'immagine di Core Image l'origine e' in basso.
    private static func place(_ call: CAPPluginCall) -> CGRect? {
        guard let x = call.getDouble("x"), let y = call.getDouble("y"), let w = call.getDouble("w"), let h = call.getDouble("h"),
              x.isFinite, y.isFinite, w.isFinite, h.isFinite, w >= 1, h >= 1, w <= 20_000, h <= 20_000,
              abs(x) <= 20_000, abs(y) <= 20_000 else { return nil }
        return CGRect(x: x, y: 1920 - y - h, width: w, height: h)
    }

    /// «#rrggbb», e nient'altro.
    private static func colour(_ text: String?) -> CIColor? {
        guard let text = text, text.count == 7, text.hasPrefix("#"), let value = UInt32(text.dropFirst(), radix: 16) else { return nil }
        return CIColor(red: CGFloat((value >> 16) & 0xFF) / 255, green: CGFloat((value >> 8) & 0xFF) / 255,
                       blue: CGFloat(value & 0xFF) / 255)
    }

    /// Come il video va girato per stare dritto: lo dice la trasformazione della sua traccia (un video verticale dell'iPhone e'
    /// orizzontale nel file, girato di un quarto).
    private static func orientation(_ t: CGAffineTransform) -> CGImagePropertyOrientation {
        if t.a == 0 && t.b == 1 && t.c == -1 && t.d == 0 { return .right }
        if t.a == 0 && t.b == -1 && t.c == 1 && t.d == 0 { return .left }
        if t.a == -1 && t.d == -1 { return .down }
        return .up
    }

    private static func compose(_ source: URL, _ card: CIImage, _ place: CGRect, _ background: CIColor, _ seconds: Double,
                                _ done: @escaping (URL?) -> Void) {
        let asset = AVURLAsset(url: source)
        guard let track = asset.tracks(withMediaType: .video).first else { done(nil); return }
        let turn = orientation(track.preferredTransform)
        let upright = track.naturalSize.applying(track.preferredTransform)
        let tall = abs(upright.height) > abs(upright.width)
        let frame = CGRect(x: 0, y: 0, width: 1080, height: 1920)
        let floor = CIImage(color: background).cropped(to: frame)
        let composition = AVMutableVideoComposition(asset: asset) { request in
            var picture = request.sourceImage
            // Dritto: se il fotogramma arriva come e' nel file (orizzontale per un video verticale), lo si gira; se arriva gia'
            // girato, no. Lo dice la forma: un mezzo giro non cambia la forma, e quello si gira sempre.
            if turn == .down || (turn != .up && (picture.extent.height > picture.extent.width) != tall) {
                picture = picture.oriented(turn)
            }
            let e = picture.extent
            picture = picture
                .transformed(by: CGAffineTransform(translationX: -e.minX, y: -e.minY))
                .transformed(by: CGAffineTransform(scaleX: place.width / e.width, y: place.height / e.height))
                .transformed(by: CGAffineTransform(translationX: place.minX, y: place.minY))
            request.finish(with: card.composited(over: picture.composited(over: floor)).cropped(to: frame), context: nil)
        }
        composition.renderSize = CGSize(width: 1080, height: 1920)
        let rate = track.nominalFrameRate > 0 ? min(max(Int32(track.nominalFrameRate.rounded()), 1), 60) : 30
        composition.frameDuration = CMTime(value: 1, timescale: rate)
        composition.colorPrimaries = AVVideoColorPrimaries_ITU_R_709_2
        composition.colorTransferFunction = AVVideoTransferFunction_ITU_R_709_2
        composition.colorYCbCrMatrix = AVVideoYCbCrMatrix_ITU_R_709_2
        guard let export = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetHighestQuality) else {
            done(nil)
            return
        }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("myono-\(UUID().uuidString).mp4")
        export.outputURL = out
        export.outputFileType = .mp4
        export.shouldOptimizeForNetworkUse = true
        export.videoComposition = composition
        export.timeRange = CMTimeRange(start: .zero,
                                       duration: CMTimeMinimum(asset.duration, CMTime(seconds: seconds, preferredTimescale: 600)))
        export.exportAsynchronously {
            if export.status == .completed {
                done(out)
            } else {
                _ = try? FileManager.default.removeItem(at: out)
                done(nil)
            }
        }
    }

    /// Il GPS di un'attivita' che corre, anche a schermo spento e con un'altra app davanti (lotto 5, 15/10): la pagina
    /// della corsa lo accende a START e RIPRENDI, lo spegne a PAUSA e STOP, e lo butta a Salva ed Elimina. Solo la pagina
    /// fidata, una chiave che e' un UUID, e il permesso della posizione gia' dato: qui non si chiede niente. fresh dice
    /// alla pagina che i punti ripartono da 1 (una chiave nuova, o l'app chiusa nel frattempo).
    @objc func startRunTracking(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            let key = call.getString("key")
            guard RunTracker.validKey(key), let key = key else { call.reject("Invalid key", "INVALID"); return }
            guard RunTracker.shared.allowed else { call.reject("Location not allowed", "PERMISSION"); return }
            let fresh = RunTracker.shared.begin(key)
            call.resolve(["tracking": true, "fresh": fresh])
        }
    }

    @objc func stopRunTracking(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            let key = call.getString("key")
            guard RunTracker.validKey(key), let key = key else { call.reject("Invalid key", "INVALID"); return }
            RunTracker.shared.stop(key, forget: call.getBool("forget") ?? false)
            call.resolve()
        }
    }

    /// I punti dopo after, in ordine; active se il telefono segue ancora questa attivita'. peek: solo active.
    @objc func runFixes(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            let key = call.getString("key")
            guard RunTracker.validKey(key), let key = key else { call.reject("Invalid key", "INVALID"); return }
            let following = RunTracker.shared.following(key)
            if call.getBool("peek") ?? false {
                call.resolve(["active": following, "fixes": [[String: Any]](), "more": false])
                return
            }
            let (fixes, more) = RunTracker.shared.after(key, Int(call.getDouble("after") ?? 0))
            let rows: [[String: Any]] = fixes.map { fix in
                var row: [String: Any] = ["seq": fix.seq, "t": fix.t, "lat": fix.lat, "lon": fix.lon, "acc": fix.acc]
                if let spd = fix.spd { row["spd"] = spd }
                return row
            }
            call.resolve(["active": following, "fixes": rows, "more": more])
        }
    }

    @objc func status(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return }
            // Cosa sa fare questo ponte, dichiarato invece che dedotto.
            //
            // La pagina lo chiedeva ai metodi che trovava addosso all'oggetto, il che risponde a
            // "esiste una funzione con questo nome" e non a "questo telefono sa leggere il sonno".
            // Sono due domande diverse dal giorno in cui i due magazzini non sanno fare le stesse
            // cose - ed e' oggi. Un contenitore vecchio non manda questa lista, e la pagina ricade
            // sui metodi: e' il motivo per cui la lista e' un campo in piu' e non un cambio.
            call.resolve(["version": 1, "provider": "HEALTHKIT",
                          "available": HKHealthStore.isHealthDataAvailable(),
                          "reads": ["steps", "energy", "sleep", "workouts", "heartRate", "heart", "series"],
                          "canOpenSettings": true, "runTracking": true])
        }
    }

    @objc func readSteps(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startStepRead(call) }
    }

    @objc func readSleep(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startSleepRead(call) }
    }

    @objc func readEnergy(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startEnergyRead(call) }
    }

    @objc func readWorkouts(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startWorkoutRead(call) }
    }

    /// Il battito di un allenamento (05/12, Luca: «Battito e grafici da Salute strada A»): una lettura per allenamento,
    /// con le altre (`begin`: una per volta), e solo di quelli che il server ha chiesto.
    @objc func readHeartRate(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startHeartRateRead(call) }
    }

    /// Every series a watch wrote to Health for one workout (13/12): pace, cadence, power, running dynamics, altitude,
    /// whatever the brand. One read at a time like the others (`begin`); the athlete asked for every chart the watch records.
    @objc func readWorkoutSeries(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startSeriesRead(call) }
    }

    /// Resting heart rate and HRV of each day (09/12): the day's average of each, on the server's calendar days.
    @objc func readHeartDays(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.startHeartDayRead(call) }
    }

    /// Chiede il permesso e basta: nessun dato attraversa il ponte, quindi nessuna conferma nostra.
    ///
    /// HealthKit **non dice** se un permesso di lettura e' stato concesso - e' una scelta di Apple,
    /// perche' saperlo rivelerebbe che quel dato esiste. Quindi `granted` qui vuol dire "la domanda
    /// e' stata posta e l'atleta ha risposto", non "ha detto di si'": la verita' la dice la lettura
    /// successiva, che torna vuota invece di fallire. La pagina non deve credere a questo campo piu'
    /// di quanto creda a un elenco vuoto.
    @objc func requestWorkoutAccess(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else {
                call.reject("Origin refused", "ORIGIN"); return
            }
            guard HKHealthStore.isHealthDataAvailable() else {
                call.reject("Health unavailable", "UNAVAILABLE"); return
            }
            var wanted = self.workoutTypes()
            if let sleep = HKObjectType.categoryType(forIdentifier: .sleepAnalysis) {
                wanted.insert(sleep)
            }
            self.store.requestAuthorization(toShare: [], read: wanted) { completed, error in
                DispatchQueue.main.async {
                    call.resolve(["version": 1, "granted": completed && error == nil])
                }
            }
        }
    }

    /// Apre le impostazioni di questa app, da cui si raggiunge la riga Salute.
    ///
    /// Su iOS non esiste un indirizzo pubblico per la schermata di Salute di un'altra app: quello
    /// che si puo' aprire e' la propria pagina in Impostazioni, dove la riga "Salute" c'e' per ogni
    /// app che ha accesso. La pagina dice cosa fare una volta arrivati, e il bottone si toglie di
    /// mezzo se l'apertura non riesce.
    @objc func openHealthSettings(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            guard self.trusted(self.bridge?.webView?.url) else {
                call.reject("Origin refused", "ORIGIN"); return
            }
            guard let url = URL(string: UIApplication.openSettingsURLString),
                  UIApplication.shared.canOpenURL(url) else {
                call.resolve(["version": 1, "opened": false]); return
            }
            UIApplication.shared.open(url, options: [:]) { opened in
                call.resolve(["version": 1, "opened": opened])
            }
        }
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

    /// L'inizio e la fine di un allenamento gia' letto, per il suo battito: al piu' sette giorni, dentro l'ultimo mese.
    private func workoutSpan(_ call: CAPPluginCall) -> WorkoutWindow? {
        guard let rawStart = call.getString("start"), let rawEnd = call.getString("end"),
              let start = parseDate(rawStart), let end = parseDate(rawEnd) else { return nil }
        let now = Date()
        guard end > start, end.timeIntervalSince(start) <= 7 * 86400,
              start >= now.addingTimeInterval(-31 * 86400), end <= now.addingTimeInterval(300) else { return nil }
        return WorkoutWindow(start: start, end: end)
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

    /// L'inizio di ogni lettura: l'origine, una lettura per volta, il tempo massimo, poi la lettura.
    ///
    /// Fino al 20/10 qui c'era una conferma nostra, «Conferma accesso ai dati salute», prima di ogni lettura - anche di
    /// quella automatica all'apertura: quattro popup a ogni sincronizzazione. Davide e Luca: «Non deve apparire un pop-up
    /// ogni volta che importiamo un dato. Una volta che l'utente ha consentito, i pop-up rimangono in vigore per sempre».
    /// Il permesso lo chiede il sistema, con il foglio di Salute, e HealthKit lo mostra solo per i tipi mai chiesti: dal
    /// 23/11 la prima lettura li chiede tutti in un foglio (`askedTypes`), e un dato nuovo fa comparire solo il suo.
    /// Restano l'origine della pagina qui sotto e il consenso tenuto dal server.
    private func begin(_ call: CAPPluginCall, confirmed: @escaping () -> Void) -> Bool {
        guard trusted(bridge?.webView?.url) else { call.reject("Origin refused", "ORIGIN"); return false }
        guard pending == nil else { call.reject("Read already active", "BUSY"); return false }
        guard HKHealthStore.isHealthDataAvailable() else { call.reject("Health unavailable", "UNAVAILABLE"); return false }
        pending = call
        let deadline = DispatchWorkItem { [weak self] in self?.cancelRead("TIMEOUT") }
        timeout = deadline
        DispatchQueue.main.asyncAfter(deadline: .now() + 180, execute: deadline)
        confirmed()
        return true
    }

    /// I tipi da chiedere a Salute: quelli di questa lettura e quelli di tutto il resto della sincronizzazione, dall'elenco
    /// `ask` della pagina (23/11). Erano quattro fogli, uno per lettura - passi, calorie, sonno, allenamenti - e un cambio di
    /// pagina fra uno e l'altro perdeva la lettura: sul telefono di Davide, al primo accesso, il sonno non arrivava mai
    /// (Luca: «non è accettabile un processo così lento e macchinoso sopratutto al primo accesso»). HealthKit mostra in un
    /// foglio solo i tipi mai chiesti, quindi chiederli tutti a ogni lettura non mostra niente dalla seconda in poi. Solo
    /// nomi da un elenco chiuso: la pagina sceglie fra le quattro letture, mai un tipo; un'app di prima della pagina non
    /// manda l'elenco, e si chiede la lettura sola.
    private func askedTypes(_ call: CAPPluginCall, own: Set<HKObjectType>) -> Set<HKObjectType> {
        var result = own
        for one in (call.getArray("ask", String.self) ?? []).prefix(6) {
            switch one {
            case "steps":
                if let steps = HKQuantityType.quantityType(forIdentifier: .stepCount) { result.insert(steps) }
            case "energy":
                for kind in dayEnergyKinds() { result.insert(kind.type) }
            case "sleep":
                if let sleep = HKObjectType.categoryType(forIdentifier: .sleepAnalysis) { result.insert(sleep) }
            case "workouts":
                result.formUnion(workoutTypes())
            case "heart":
                result.formUnion(heartDayTypes())
            default:
                break
            }
        }
        return result
    }

    private func startStepRead(_ call: CAPPluginCall) {
        guard let plan = windows(call), let type = HKQuantityType.quantityType(forIdentifier: .stepCount)
            else { call.reject("Invalid read window", "INVALID"); return }
        let asked = askedTypes(call, own: [type])
        // La chiusura passa per nome e non in coda: dentro alla condizione di un `guard` una
        // trailing closure non si puo' scrivere, perche' la graffa che apre il blocco e quella che
        // apre l'`else` sono la stessa cosa per il parser. Scritta in coda, questo file non
        // compilava affatto - "missing argument for parameter 'confirmed'", "cannot find 'weak' in
        // scope" - e l'unico posto dove si vedeva era il job iOS della CI.
        guard begin(call,
                    confirmed: { [weak self] in
            self?.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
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

    // MARK: - Le calorie del giorno

    /// Le calorie attive e quelle a riposo di ogni giorno, con il loro popup come passi, sonno e allenamenti (20/10, Luca:
    /// «il permesso di leggere le calorie lo deve mostrare come i pop up dei passi, sonno, ecc»). Stesse finestre dei
    /// passi; la pagina le unisce ai giorni dei passi prima di mandarli. Un permesso negato le lascia fuori, e i passi
    /// arrivano lo stesso.
    private func startEnergyRead(_ call: CAPPluginCall) {
        let energy = dayEnergyKinds()
        guard let plan = windows(call), !energy.isEmpty
            else { call.reject("Invalid read window", "INVALID"); return }
        let asked = askedTypes(call, own: Set<HKObjectType>(energy.map { $0.type as HKObjectType }))
        // La chiusura passa per nome, non in coda: vedi la nota in startStepRead.
        guard begin(call,
                    confirmed: { [weak self] in
            self?.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    self.readNextEnergy(plan, index: 0, energy: energy, rows: [], call: call)
                }
            }
        }) else { return }
    }

    /// Un giorno per volta, un tipo per volta: quattordici somme piccole invece di una grande.
    private func readNextEnergy(_ windows: [Window], index: Int, energy: [EnergyKind],
                                rows: [JSObject], call: CAPPluginCall) {
        guard pending === call else { return }
        guard trusted(bridge?.webView?.url) else { cancelRead("ORIGIN"); return }
        guard index < windows.count else {
            finish(call, ["version": 1, "provider": "HEALTHKIT", "days": rows])
            return
        }
        let window = windows[index]
        addEnergy(window, to: ["date": window.date], kinds: energy[...], call: call) { [weak self] day in
            // Un giorno senza nessuna delle due somme non si manda: null non e' zero.
            let next = day.count > 1 ? rows + [day] : rows
            self?.readNextEnergy(windows, index: index + 1, energy: energy, rows: next, call: call)
        }
    }

    /// Un tipo di calorie della giornata: il tipo di HealthKit, il nome nel giorno, il tetto del server.
    private struct EnergyKind {
        let type: HKQuantityType
        let key: String
        let most: Double
    }

    /// Le attive e il riposo, con i tetti di `HealthStepsUpload.Day` (20000 e 10000 kcal).
    private func dayEnergyKinds() -> [EnergyKind] {
        var kinds: [EnergyKind] = []
        if let type = HKQuantityType.quantityType(forIdentifier: .activeEnergyBurned) {
            kinds.append(EnergyKind(type: type, key: "activeKcal", most: 20000))
        }
        if let type = HKQuantityType.quantityType(forIdentifier: .basalEnergyBurned) {
            kinds.append(EnergyKind(type: type, key: "basalKcal", most: 10000))
        }
        return kinds
    }

    /// Le calorie del giorno, un tipo per volta, sommate da HealthKit come i passi (l'orologio e il telefono
    /// non si contano due volte: lo fa la somma statistica, non noi). Una somma che manca - permesso negato,
    /// HealthKit non lo dice - o fuori dai tetti resta fuori dal giorno: null non è zero.
    private func addEnergy(_ window: Window, to day: JSObject, kinds: ArraySlice<EnergyKind>,
                           call: CAPPluginCall, done: @escaping (JSObject) -> Void) {
        guard pending === call else { return }
        guard let kind = kinds.first else { done(day); return }
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end,
                                                    options: .strictStartDate)
        let query = HKStatisticsQuery(quantityType: kind.type, quantitySamplePredicate: predicate,
                                      options: .cumulativeSum) { [weak self] _, statistics, _ in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                var next = day
                if let value = statistics?.sumQuantity()?.doubleValue(for: .kilocalorie()),
                   value.isFinite, value >= 0, value <= kind.most {
                    next[kind.key] = Int(value.rounded())
                }
                // Un errore qui non ferma la lettura: i passi ci sono, e le calorie restano fuori.
                self.addEnergy(window, to: next, kinds: kinds.dropFirst(), call: call, done: done)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    // MARK: - Il sonno

    private func startSleepRead(_ call: CAPPluginCall) {
        guard let plan = windows(call),
              let type = HKObjectType.categoryType(forIdentifier: .sleepAnalysis)
            else { call.reject("Invalid read window", "INVALID"); return }
        let asked = askedTypes(call, own: [type])
        // La chiusura passa per nome, non in coda: vedi la nota in startStepRead.
        guard begin(call,
                    confirmed: { [weak self] in
            self?.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    self.readNextNight(plan, index: 0, type: type, rows: [], call: call)
                }
            }
        }) else { return }
    }

    /// Una notte per volta, in sequenza: sette query piccole invece di una grande.
    private func readNextNight(_ windows: [Window], index: Int, type: HKCategoryType,
                               rows: [JSObject], call: CAPPluginCall) {
        guard pending === call else { return }
        guard index < windows.count else {
            finish(call, ["version": 1, "provider": "HEALTHKIT", "nights": rows])
            return
        }
        let window = windows[index]
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end,
                                                    options: [])
        let query = HKSampleQuery(sampleType: type, predicate: predicate,
                                  limit: HKObjectQueryNoLimit, sortDescriptors: nil) {
            [weak self] _, samples, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                guard error == nil else { self.cancelRead("READ_FAILED"); return }
                var next = rows
                let read = samples as? [HKCategorySample] ?? []
                let minutes = self.minutesAsleep(read, within: window)
                if minutes > 0 {
                    var row = JSObject()
                    row["date"] = window.date
                    row["minutes"] = minutes
                    if let stages = self.sleepStages(read, within: window) { row["stages"] = stages }
                    next.append(row)
                }
                self.readNextNight(windows, index: index + 1, type: type, rows: next, call: call)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    /// Quanto si è dormito in quella finestra, in minuti.
    ///
    /// Tre cose che Health Connect fa da solo e qui vanno fatte a mano, ed è tutta la differenza fra
    /// le due metà:
    ///
    /// 1. **«A letto» non è «dormito».** HealthKit dà un campione per tratto, con un valore che dice
    ///    cos'era quel tratto: `inBed` è essere a letto a leggere, `awake` è essersi svegliati nel
    ///    mezzo. Solo i tre `asleep*` sono sonno. Sommare tutto gonfierebbe ogni notte.
    /// 2. **Gli intervalli si sovrappongono.** Se l'orologio e il telefono scrivono la stessa notte,
    ///    sommare le durate la conta due volte. Si uniscono prima gli intervalli che si toccano, poi
    ///    si somma - è la differenza fra sette ore e quattordici.
    /// 3. **I bordi si tagliano.** Un tratto che comincia prima della finestra o finisce dopo conta
    ///    solo per la parte dentro, altrimenti una dormita lunga verrebbe attribuita per intero a
    ///    due notti.
    private func minutesAsleep(_ samples: [HKCategorySample], within window: Window) -> Int {
        var asleep: [(start: Date, end: Date)] = []
        for sample in samples {
            guard isAsleep(sample) else { continue }
            let start = max(sample.startDate, window.start)
            let end = min(sample.endDate, window.end)
            if end > start { asleep.append((start, end)) }
        }
        guard !asleep.isEmpty else { return 0 }
        asleep.sort { $0.start < $1.start }
        var merged: [(start: Date, end: Date)] = [asleep[0]]
        for piece in asleep.dropFirst() {
            let last = merged[merged.count - 1]
            if piece.start <= last.end {
                if piece.end > last.end { merged[merged.count - 1] = (last.start, piece.end) }
            } else {
                merged.append(piece)
            }
        }
        let seconds = merged.reduce(0.0) { $0 + $1.end.timeIntervalSince($1.start) }
        return min(1200, max(0, Int(seconds / 60)))
    }

    /// The night as stretches of one stage, in minutes from the window's start (15/12, the sleep in steps; the same rule on
    /// Android). Every minute takes the strongest stage written on it - deep and REM over awake, awake over core, core over a
    /// sleep with no stage - so a watch and a phone writing the same night do not stack; the awake minutes before falling asleep
    /// and after waking are left out. Nil when the night has no stage, or more than the server's 240 stretches.
    private func sleepStages(_ samples: [HKCategorySample], within window: Window) -> [JSValue]? {
        let length = min(1080, Int(window.end.timeIntervalSince(window.start) / 60))
        guard length > 0 else { return nil }
        var minute = [Int](repeating: 0, count: length)
        for sample in samples {
            let code = stageCode(sample)
            guard code > 0 else { continue }
            let from = max(0, Int(sample.startDate.timeIntervalSince(window.start) / 60))
            let to = min(length, Int((sample.endDate.timeIntervalSince(window.start) / 60).rounded(.up)))
            guard to > from else { continue }
            for i in from..<to where code > minute[i] { minute[i] = code }
        }
        return compactStages(minute)
    }

    /// 1 a sleep of no stage and 2 core, both «CORE»; 3 awake, 4 REM, 5 deep; 0 nothing or in bed. The order is the strength.
    private func stageCode(_ sample: HKCategorySample) -> Int {
        if sample.value == HKCategoryValueSleepAnalysis.awake.rawValue { return 3 }
        if #available(iOS 16.0, *) {
            switch sample.value {
            case HKCategoryValueSleepAnalysis.asleepUnspecified.rawValue: return 1
            case HKCategoryValueSleepAnalysis.asleepCore.rawValue: return 2
            case HKCategoryValueSleepAnalysis.asleepREM.rawValue: return 4
            case HKCategoryValueSleepAnalysis.asleepDeep.rawValue: return 5
            default: return 0
            }
        }
        return sample.value == HKCategoryValueSleepAnalysis.asleep.rawValue ? 1 : 0
    }

    /// The minutes as stretches: one per run of the same stage, a minute with nothing breaks the run, awake at the two ends goes.
    private func compactStages(_ minute: [Int]) -> [JSValue]? {
        let names = ["", "CORE", "CORE", "AWAKE", "REM", "DEEP"]
        var stretches: [(stage: String, from: Int, to: Int)] = []
        for (i, code) in minute.enumerated() where code > 0 {
            let name = names[code]
            if let last = stretches.last, last.stage == name, last.to == i {
                stretches[stretches.count - 1].to = i + 1
            } else {
                stretches.append((name, i, i + 1))
            }
        }
        while stretches.first?.stage == "AWAKE" { stretches.removeFirst() }
        while stretches.last?.stage == "AWAKE" { stretches.removeLast() }
        guard !stretches.isEmpty, stretches.count <= 240 else { return nil }
        return stretches.map { stretch -> JSValue in
            ["stage": stretch.stage, "from": stretch.from, "to": stretch.to] as JSObject
        }
    }

    /// I valori che significano «sta dormendo», con il gradino per iOS 16 dove si sono divisi.
    private func isAsleep(_ sample: HKCategorySample) -> Bool {
        if #available(iOS 16.0, *) {
            return sample.value == HKCategoryValueSleepAnalysis.asleepCore.rawValue
                || sample.value == HKCategoryValueSleepAnalysis.asleepDeep.rawValue
                || sample.value == HKCategoryValueSleepAnalysis.asleepREM.rawValue
                || sample.value == HKCategoryValueSleepAnalysis.asleepUnspecified.rawValue
        }
        return sample.value == HKCategoryValueSleepAnalysis.asleep.rawValue
    }

    private func workoutTypes() -> Set<HKObjectType> {
        var result: Set<HKObjectType> = [HKObjectType.workoutType()]
        let identifiers: [HKQuantityTypeIdentifier] = [.activeEnergyBurned, .basalEnergyBurned, .heartRate,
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
        let asked = askedTypes(call, own: workoutTypes())
        // Per nome, come sopra.
        guard begin(call,
                    confirmed: { [weak self] in
            guard let self = self else { return }
            self.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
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
                let read = considered.compactMap { workout -> (HKWorkout, JSObject)? in
                    guard let row = self.workoutRow(workout, inside: window) else { return nil }
                    return (workout, row)
                }
                // Cominciate dentro la finestra ma non ancora finite: si contano e non si
                // importano, come su Android. Il predicato e' .strictStartDate, quindi l'inizio e'
                // gia' dentro per costruzione e resta da guardare solo la fine.
                let unfinished = considered.filter { $0.endDate > window.end }.count
                let truncated = all.count > 500
                self.withLaps(read, call: call) { [weak self] workouts in
                    self?.finish(call, ["version": 1, "provider": "HEALTHKIT",
                                        "workouts": workouts, "truncated": truncated,
                                        "skipped": unfinished])
                }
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
        // L'app che l'ha registrato non attraversa il ponte (scan S-164: quale app usa l'atleta e' un dato in piu' da
        // non chiedere). Dal 05/12 ne passa la sola marca, se e' una di quelle che si conoscono, per la targhetta
        // «Myono+Garmin» (Luca: «Etichetta myono+salute o myono+garmin, myono+suunto ecc»).
        if let brand = brandOf(workout.sourceRevision) { row["brand"] = brand }
        let moving = Int(workout.duration.rounded())
        if moving >= 1, moving <= Int(elapsed.rounded(.down)) { row["movingTimeSeconds"] = moving }
        if let distance = workout.totalDistance?.doubleValue(for: .meter()),
           distance.isFinite, distance > 0, distance <= 1_000_000 { row["distanceMeters"] = distance }
        if let calories = workoutCalories(workout),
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

    /// Le calorie totali dell'allenamento, attive più riposo, come il server le salva.
    ///
    /// Dalle statistiche del workout (iOS 16): `totalEnergyBurned` è deprecato e sui telefoni recenti arriva
    /// vuoto, e gli allenamenti da Apple Salute arrivavano senza calorie (Luca, 20/10). Senza il riposo -
    /// un'app che non lo scrive - restano le attive: il server ne toglie il riposo dei minuti, e una cifra
    /// un po' bassa è meglio di nessuna. Prima di iOS 16, e dove le statistiche mancano, il campo di prima.
    private func workoutCalories(_ workout: HKWorkout) -> Double? {
        if #available(iOS 16.0, *),
           let activeType = HKQuantityType.quantityType(forIdentifier: .activeEnergyBurned),
           let active = workout.statistics(for: activeType)?.sumQuantity()?.doubleValue(for: .kilocalorie()) {
            var basal = 0.0
            if let basalType = HKQuantityType.quantityType(forIdentifier: .basalEnergyBurned),
               let value = workout.statistics(for: basalType)?.sumQuantity()?.doubleValue(for: .kilocalorie()),
               value.isFinite, value >= 0 {
                basal = value
            }
            return active + basal
        }
        return workout.totalEnergyBurned?.doubleValue(for: .kilocalorie())
    }

    // MARK: - La marca e il battito (05/12)

    /// Le marche che si riconoscono dal nome dell'app, in quest'ordine: le stesse chiavi di DeviceBrand sul server, del
    /// plugin Android e di health-sync.js (TheBrandsAreOneListTest). Il nome dell'app resta qui.
    private let brandMarks: [String] = ["garmin", "suunto", "polar", "coros", "wahoo", "strava", "zwift"]

    /// La marca dell'app che ha registrato l'allenamento, o nil. L'Apple Watch e' l'app Allenamento di Apple su un
    /// orologio: un'app di Apple, con il prodotto che comincia con «Watch».
    private func brandOf(_ revision: HKSourceRevision) -> String? {
        let bundle = revision.source.bundleIdentifier.lowercased()
        if let mark = brandMarks.first(where: { bundle.contains($0) }) { return mark }
        if bundle.hasPrefix("com.apple."), revision.productType?.hasPrefix("Watch") == true { return "apple_watch" }
        return nil
    }

    /// Quanti punti al piu' per un allenamento: come TelemetryIntake.MOST_SAMPLES_KEPT sul server.
    private let mostHeartRatePoints = 3600

    private func startHeartRateRead(_ call: CAPPluginCall) {
        guard let span = workoutSpan(call), let type = HKQuantityType.quantityType(forIdentifier: .heartRate)
            else { call.reject("Invalid read window", "INVALID"); return }
        let asked = askedTypes(call, own: [type])
        // Per nome, come sopra.
        guard begin(call,
                    confirmed: { [weak self] in
            guard let self = self else { return }
            self.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    self.queryHeartRate(span, type: type, call: call)
                }
            }
        }) else { return }
    }

    /// Una query sola: le medie del battito a passi di qualche secondo, dall'inizio dell'allenamento, fatte da HealthKit
    /// (`HKStatisticsCollectionQuery`), quindi senza tenere in memoria i campioni. Il passo e' di cinque secondi, o piu'
    /// largo quanto serve a stare in `mostHeartRatePoints`: un'ora sono 720 punti, un'ultra di dieci ore uno ogni dieci
    /// secondi. Un passo senza battiti non c'e'; un valore impossibile nemmeno.
    private func queryHeartRate(_ span: WorkoutWindow, type: HKQuantityType, call: CAPPluginCall) {
        let seconds = span.end.timeIntervalSince(span.start)
        let step = max(5, Int(((seconds + 1) / Double(mostHeartRatePoints)).rounded(.up)))
        var interval = DateComponents()
        interval.second = step
        let predicate = HKQuery.predicateForSamples(withStart: span.start, end: span.end, options: [])
        let query = HKStatisticsCollectionQuery(quantityType: type, quantitySamplePredicate: predicate,
                                                options: .discreteAverage, anchorDate: span.start,
                                                intervalComponents: interval)
        query.initialResultsHandler = { [weak self] _, collection, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                guard error == nil, let collection = collection else { self.cancelRead("READ_FAILED"); return }
                let unit = HKUnit.count().unitDivided(by: .minute())
                var offsets: [Int] = []
                var beats: [Int] = []
                collection.enumerateStatistics(from: span.start, to: span.end) { statistics, stop in
                    guard offsets.count < self.mostHeartRatePoints else { stop.pointee = true; return }
                    guard let value = self.boundedInt(statistics.averageQuantity()?.doubleValue(for: unit), 25, 250)
                        else { return }
                    let offset = Int(statistics.startDate.timeIntervalSince(span.start).rounded())
                    guard offset >= 0, Double(offset) <= seconds, offset > (offsets.last ?? -1) else { return }
                    offsets.append(offset)
                    beats.append(value)
                }
                self.finish(call, ["version": 1, "provider": "HEALTHKIT", "offsets": offsets, "heartRate": beats])
            }
        }
        queries.append(query)
        store.execute(query)
    }

    // MARK: - The series of a workout (13/12)

    /// One quantity a workout series reads: buckets sum it (steps, distance) or average it (everything else).
    private struct SeriesKind {
        let key: String
        let type: HKQuantityType
        let unit: HKUnit
        let sum: Bool
    }

    /// The state of one series read, on the main queue only. The route's last location lives here and nowhere else:
    /// it is needed for the distance between fixes, and never leaves this object.
    private final class SeriesRead {
        let start: Date
        let seconds: Double
        let step: Int
        let most: Int
        var workout: HKWorkout?
        var values: [String: [Int: Double]] = [:]
        var altitudeSum: [Int: Double] = [:]
        var altitudeCount: [Int: Int] = [:]
        var routeMoved: [Int: Double] = [:]
        var last: CLLocation?

        init(start: Date, end: Date, step: Int, most: Int) {
            self.start = start
            self.seconds = end.timeIntervalSince(start)
            self.step = step
            self.most = most
        }

        /// The bucket of a moment; the epsilon keeps a bucket start computed by HealthKit off the previous bucket.
        func bucket(_ date: Date) -> Int? {
            let offset = date.timeIntervalSince(start)
            guard offset >= 0, offset <= seconds else { return nil }
            let index = Int(offset / Double(step) + 1e-6)
            return index < most ? index : nil
        }

        /// How long a bucket really is: the last one ends with the workout.
        func length(_ index: Int) -> Double? {
            let value = min(Double(step), seconds - Double(index * step))
            return value >= 1 ? value : nil
        }

        /// Altitude per bucket, and the distance between consecutive valid fixes.
        func add(_ locations: [CLLocation]) {
            for location in locations {
                guard let index = bucket(location.timestamp) else { continue }
                if location.verticalAccuracy >= 0, location.altitude.isFinite {
                    altitudeSum[index, default: 0] += location.altitude
                    altitudeCount[index, default: 0] += 1
                }
                guard location.horizontalAccuracy >= 0 else { continue }
                if let previous = last {
                    let metres = location.distance(from: previous)
                    if metres.isFinite, metres >= 0 { routeMoved[index, default: 0] += metres }
                }
                last = location
            }
        }
    }

    /// The quantities a series reads, only those the running iOS knows: running dynamics from iOS 16, cycling from 17.
    private func seriesKinds() -> [SeriesKind] {
        var kinds: [SeriesKind] = []
        func add(_ key: String, _ identifier: HKQuantityTypeIdentifier, _ unit: HKUnit, sum: Bool = false) {
            if let type = HKQuantityType.quantityType(forIdentifier: identifier) {
                kinds.append(SeriesKind(key: key, type: type, unit: unit, sum: sum))
            }
        }
        let perMinute = HKUnit.count().unitDivided(by: .minute())
        let metresPerSecond = HKUnit.meter().unitDivided(by: .second())
        add("heartRate", .heartRate, perMinute)
        add("steps", .stepCount, .count(), sum: true)
        add("walkRunDistance", .distanceWalkingRunning, .meter(), sum: true)
        add("cycleDistance", .distanceCycling, .meter(), sum: true)
        if #available(iOS 16.0, *) {
            add("runningSpeed", .runningSpeed, metresPerSecond)
            add("runningPower", .runningPower, .watt())
            add("groundContact", .runningGroundContactTime, .secondUnit(with: .milli))
            add("verticalOscillation", .runningVerticalOscillation, .meterUnit(with: .centi))
            add("strideLength", .runningStrideLength, .meter())
        }
        if #available(iOS 17.0, *) {
            add("cyclingSpeed", .cyclingSpeed, metresPerSecond)
            add("cyclingCadence", .cyclingCadence, perMinute)
            add("cyclingPower", .cyclingPower, .watt())
        }
        return kinds
    }

    /// Asks for the workout, its route and every series type in the one sheet, then reads the workout (its sport and
    /// source), the series and the route, in this order. Any brand: nothing is filtered by the app that wrote it.
    private func startSeriesRead(_ call: CAPPluginCall) {
        let rawId = call.getString("externalId")
        let id = rawId.flatMap { UUID(uuidString: $0) }
        guard let span = workoutSpan(call), rawId == nil || id != nil
            else { call.reject("Invalid read window", "INVALID"); return }
        let kinds = seriesKinds()
        var own: Set<HKObjectType> = [HKObjectType.workoutType(), HKSeriesType.workoutRoute()]
        for kind in kinds { own.insert(kind.type) }
        let asked = askedTypes(call, own: own)
        // By name, as above.
        guard begin(call,
                    confirmed: { [weak self] in
            guard let self = self else { return }
            self.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    let seconds = span.end.timeIntervalSince(span.start)
                    let step = max(5, Int(((seconds + 1) / Double(self.mostHeartRatePoints)).rounded(.up)))
                    let read = SeriesRead(start: span.start, end: span.end, step: step, most: self.mostHeartRatePoints)
                    self.findWorkout(id, read: read, call: call) { [weak self] in
                        self?.readSeriesKinds(kinds[...], read: read, call: call) { [weak self] in
                            self?.readRoutes(read, call: call) { [weak self] in
                                guard let self = self else { return }
                                self.finish(call, self.seriesResult(read))
                            }
                        }
                    }
                }
            }
        }) else { return }
    }

    /// The workout the page names by the id `readWorkouts` sent; none found leaves sport and route unknown.
    private func findWorkout(_ id: UUID?, read: SeriesRead, call: CAPPluginCall, then: @escaping () -> Void) {
        guard pending === call else { return }
        guard let id = id else { then(); return }
        let query = HKSampleQuery(sampleType: HKObjectType.workoutType(), predicate: HKQuery.predicateForObject(with: id),
                                  limit: 1, sortDescriptors: nil) { [weak self] _, samples, _ in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                read.workout = samples?.first as? HKWorkout
                then()
            }
        }
        queries.append(query)
        store.execute(query)
    }

    /// One bucketed statistic per type, one after another, every source in the window. Where sources overlap (a watch
    /// and the phone) the workout's own source wins for the whole series when it wrote any, so one chart never mixes
    /// two devices; otherwise HealthKit's merge of all of them. A type that fails or is denied stays empty.
    private func readSeriesKinds(_ kinds: ArraySlice<SeriesKind>, read: SeriesRead, call: CAPPluginCall,
                                 then: @escaping () -> Void) {
        guard pending === call else { return }
        guard let kind = kinds.first else { then(); return }
        var interval = DateComponents()
        interval.second = read.step
        let end = read.start.addingTimeInterval(read.seconds)
        let predicate = HKQuery.predicateForSamples(withStart: read.start, end: end, options: [])
        let options: HKStatisticsOptions = kind.sum ? [.cumulativeSum, .separateBySource]
                                                    : [.discreteAverage, .separateBySource]
        let query = HKStatisticsCollectionQuery(quantityType: kind.type, quantitySamplePredicate: predicate,
                                                options: options, anchorDate: read.start,
                                                intervalComponents: interval)
        query.initialResultsHandler = { [weak self] _, collection, _ in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                let source = read.workout?.sourceRevision.source.bundleIdentifier
                var mine: [Int: Double] = [:]
                var all: [Int: Double] = [:]
                collection?.enumerateStatistics(from: read.start, to: end) { statistics, _ in
                    guard let index = read.bucket(statistics.startDate) else { return }
                    let merged = kind.sum ? statistics.sumQuantity() : statistics.averageQuantity()
                    if let value = self.seriesValue(merged, kind.unit) { all[index] = value }
                    if let source = source,
                       let match = statistics.sources?.first(where: { $0.bundleIdentifier == source }) {
                        let own = kind.sum ? statistics.sumQuantity(for: match) : statistics.averageQuantity(for: match)
                        if let value = self.seriesValue(own, kind.unit) { mine[index] = value }
                    }
                }
                let chosen = mine.isEmpty ? all : mine
                if !chosen.isEmpty { read.values[kind.key] = chosen }
                self.readSeriesKinds(kinds.dropFirst(), read: read, call: call, then: then)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    /// A quantity in the unit asked; an incompatible unit would raise an Objective-C exception, so it is checked first.
    private func seriesValue(_ quantity: HKQuantity?, _ unit: HKUnit) -> Double? {
        guard let quantity = quantity, quantity.is(compatibleWith: unit) else { return nil }
        let value = quantity.doubleValue(for: unit)
        return value.isFinite ? value : nil
    }

    /// The workout's own routes, oldest first; no workout or no route leaves altitude null.
    private func readRoutes(_ read: SeriesRead, call: CAPPluginCall, then: @escaping () -> Void) {
        guard pending === call else { return }
        guard let workout = read.workout else { then(); return }
        let order = NSSortDescriptor(key: HKSampleSortIdentifierStartDate, ascending: true)
        let query = HKSampleQuery(sampleType: HKSeriesType.workoutRoute(),
                                  predicate: HKQuery.predicateForObjects(from: workout),
                                  limit: 20, sortDescriptors: [order]) { [weak self] _, samples, _ in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                let routes = samples as? [HKWorkoutRoute] ?? []
                self.readRoute(routes[...], read: read, call: call, then: then)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    /// The locations of one route arrive in batches until `done`; each batch is folded into altitude and distance
    /// and dropped. The gap between two routes (a pause) is not counted as distance.
    private func readRoute(_ routes: ArraySlice<HKWorkoutRoute>, read: SeriesRead, call: CAPPluginCall,
                           then: @escaping () -> Void) {
        guard pending === call else { return }
        guard let route = routes.first else { then(); return }
        read.last = nil
        var ended = false
        let query = HKWorkoutRouteQuery(route: route) { [weak self] _, locations, done, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call, !ended else { return }
                read.add(locations ?? [])
                guard done || error != nil else { return }
                ended = true
                self.readRoute(routes.dropFirst(), read: read, call: call, then: then)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    private func seriesInt(_ value: Double, _ low: Double, _ high: Double) -> JSValue? {
        guard let number = boundedInt(value, low, high) else { return nil }
        return number
    }

    private func seriesDouble(_ value: Double, _ low: Double, _ high: Double, places: Double) -> JSValue? {
        guard value.isFinite, value >= low, value <= high else { return nil }
        return (value * places).rounded() / places
    }

    /// The page's arrays: one offset per bucket with at least one value, every key the same length, null where a
    /// series has nothing or a value is out of range. The sport picks the source first; the other is the fallback.
    private func seriesResult(_ read: SeriesRead) -> JSObject {
        let cycling = read.workout?.workoutActivityType == .cycling
        func first(_ keys: [String]) -> [Int: Double] {
            for key in keys { if let values = read.values[key], !values.isEmpty { return values } }
            return [:]
        }
        var moved = first(cycling ? ["cycleDistance", "walkRunDistance"] : ["walkRunDistance", "cycleDistance"])
        if moved.isEmpty { moved = read.routeMoved }
        var speed = first(cycling ? ["cyclingSpeed", "runningSpeed"] : ["runningSpeed", "cyclingSpeed"])
        if speed.isEmpty {
            for (index, metres) in moved {
                if let length = read.length(index) { speed[index] = metres / length }
            }
        }
        let steps = read.values["steps"] ?? [:]
        let rpm = read.values["cyclingCadence"] ?? [:]
        var cadence: [Int: Double] = [:]
        let useSteps = cycling ? rpm.isEmpty : !steps.isEmpty
        if useSteps {
            for (index, count) in steps {
                if let length = read.length(index) { cadence[index] = count * 60 / length }
            }
        } else {
            cadence = rpm
        }
        var distance: [Int: Double] = [:]
        var travelled = 0.0
        for index in moved.keys.sorted() {
            guard let metres = moved[index], metres >= 0 else { continue }
            travelled += metres
            distance[index] = travelled
        }
        var altitude: [Int: Double] = [:]
        for (index, sum) in read.altitudeSum {
            if let count = read.altitudeCount[index], count > 0 { altitude[index] = sum / Double(count) }
        }

        var columns: [String: [Int: JSValue]] = [:]
        func put(_ key: String, _ source: [Int: Double], _ convert: (Double) -> JSValue?) {
            var column: [Int: JSValue] = [:]
            for (index, value) in source {
                if let out = convert(value) { column[index] = out }
            }
            columns[key] = column
        }
        put("heartRate", read.values["heartRate"] ?? [:]) { self.seriesInt($0, 25, 250) }
        put("speed", speed) { self.seriesDouble($0, 0, 30, places: 1000) }
        put("cadence", cadence) { self.seriesInt($0, 0, 250) }
        put("power", first(cycling ? ["cyclingPower", "runningPower"] : ["runningPower", "cyclingPower"])) {
            self.seriesInt($0, 0, 2500)
        }
        put("altitude", altitude) { self.seriesDouble($0, -500, 9000, places: 10) }
        put("distance", distance) { self.seriesDouble($0, 0, 1_000_000, places: 10) }
        put("groundContact", read.values["groundContact"] ?? [:]) { self.seriesInt($0, 100, 2000) }
        // HealthKit keeps vertical oscillation in centimetres; the page and the server want millimetres.
        put("verticalOscillation", read.values["verticalOscillation"] ?? [:]) {
            self.seriesDouble($0 * 10, 0, 300, places: 10)
        }
        put("strideLength", read.values["strideLength"] ?? [:]) { self.seriesDouble($0, 0.2, 3, places: 1000) }

        let keys = ["heartRate", "speed", "cadence", "power", "altitude", "distance", "groundContact",
                    "verticalOscillation", "strideLength"]
        var buckets = Set<Int>()
        for key in keys {
            if let column = columns[key] { buckets.formUnion(column.keys) }
        }
        let ordered = buckets.sorted()
        let offsets: [Int] = ordered.map { $0 * read.step }
        var result: JSObject = ["version": 1, "provider": "HEALTHKIT", "step": read.step, "offsets": offsets]
        var found = JSObject()
        for key in keys {
            let column = columns[key] ?? [:]
            let values: [JSValue] = ordered.map { index -> JSValue in column[index] ?? (NSNull() as JSValue) }
            result[key] = values
            found[key] = column.count
        }
        result["found"] = found
        return result
    }

    // MARK: - I lap

    /// Una distanza da chiedere a HealthKit: il lap `lap` dell'allenamento in posizione `row`.
    private struct LapQuery {
        let row: Int
        let lap: Int
        let workout: HKWorkout
        let interval: DateInterval
        let type: HKQuantityType
    }

    /// Quante statistiche si chiedono al piu' in una lettura: oltre, i lap arrivano senza distanza e
    /// la lettura resta dentro al suo tempo. Seicento sono un mese di corse con dieci lap l'una.
    private let mostLapQueries = 600

    /// I lap dell'allenamento, come li ha scritti l'app (Luca, 25/09: «I lap servono assolutamente
    /// anche con healthkit e connect»). HealthKit li tiene come eventi dell'allenamento: i `.lap`, e
    /// quando non ce ne sono i `.segment`. Si tengono quelli dentro all'allenamento, in ordine e senza
    /// sovrapposizioni, al piu' 500 come sul server.
    private func lapIntervals(_ workout: HKWorkout) -> [DateInterval] {
        let events = workout.workoutEvents ?? []
        let laps = intervals(of: events.filter { $0.type == .lap }, in: workout)
        return laps.isEmpty ? intervals(of: events.filter { $0.type == .segment }, in: workout) : laps
    }

    /// Gli intervalli di una serie di eventi. Un'app scrive un lap come un intervallo; un'altra come
    /// un segno senza durata, e allora il lap e' il tratto fra un segno e il successivo, dall'inizio
    /// alla fine dell'allenamento.
    private func intervals(of events: [HKWorkoutEvent], in workout: HKWorkout) -> [DateInterval] {
        var spans = events.map { $0.dateInterval }.filter { $0.duration > 0 }
        if spans.isEmpty, !events.isEmpty {
            let marks = events.map { $0.dateInterval.start }
                .filter { $0 > workout.startDate && $0 < workout.endDate }.sorted()
            let bounds = [workout.startDate] + marks + [workout.endDate]
            spans = zip(bounds, bounds.dropFirst()).map { DateInterval(start: $0, end: $1) }
        }
        var kept: [DateInterval] = []
        for span in spans.sorted(by: { $0.start < $1.start }) {
            if kept.count == 500 { break }
            guard span.duration > 0, span.duration <= 86_400,
                  span.start >= workout.startDate, span.end <= workout.endDate else { continue }
            if let last = kept.last, span.start < last.end { continue }
            kept.append(span)
        }
        return kept
    }

    /// La distanza che conta per lo sport: quella che l'allenamento ha registrato.
    private func distanceType(_ activity: HKWorkoutActivityType) -> HKQuantityType? {
        switch activity {
        case .running, .walking, .hiking:
            return HKQuantityType.quantityType(forIdentifier: .distanceWalkingRunning)
        case .cycling: return HKQuantityType.quantityType(forIdentifier: .distanceCycling)
        case .swimming: return HKQuantityType.quantityType(forIdentifier: .distanceSwimming)
        default: return nil
        }
    }

    /// Mette i lap nelle righe: il tempo dall'evento, la distanza da una statistica per lap, sulle
    /// registrazioni legate all'allenamento. Una distanza che non si legge lascia il lap senza: un lap
    /// senza distanza vale piu' di un allenamento non letto.
    private func withLaps(_ read: [(HKWorkout, JSObject)], call: CAPPluginCall,
                          done: @escaping ([JSObject]) -> Void) {
        var laps: [[JSObject]] = []
        var jobs: [LapQuery] = []
        for (row, item) in read.enumerated() {
            let intervals = lapIntervals(item.0)
            laps.append(intervals.map { interval -> JSObject in ["elapsedSeconds": interval.duration] })
            guard let type = distanceType(item.0.workoutActivityType) else { continue }
            for (lap, interval) in intervals.enumerated() where jobs.count < mostLapQueries {
                jobs.append(LapQuery(row: row, lap: lap, workout: item.0, interval: interval, type: type))
            }
        }
        readLapDistance(jobs, index: 0, laps: laps, call: call) { measured in
            var rows = read.map { $0.1 }
            for row in rows.indices where !measured[row].isEmpty { rows[row]["laps"] = measured[row] }
            done(rows)
        }
    }

    /// Una statistica alla volta, come i passi (`readNext`): la catena si ferma se la lettura e'
    /// stata annullata.
    private func readLapDistance(_ jobs: [LapQuery], index: Int, laps: [[JSObject]],
                                 call: CAPPluginCall, done: @escaping ([[JSObject]]) -> Void) {
        guard pending === call else { return }
        guard index < jobs.count else { done(laps); return }
        let job = jobs[index]
        let predicate = NSCompoundPredicate(andPredicateWithSubpredicates: [
            HKQuery.predicateForObjects(from: job.workout),
            HKQuery.predicateForSamples(withStart: job.interval.start, end: job.interval.end, options: [])
        ])
        let query = HKStatisticsQuery(quantityType: job.type, quantitySamplePredicate: predicate,
                                      options: .cumulativeSum) { [weak self] _, statistics, _ in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                var updated = laps
                if let meters = statistics?.sumQuantity()?.doubleValue(for: .meter()),
                   meters.isFinite, meters >= 0, meters <= 1_000_000 {
                    updated[job.row][job.lap]["distanceMeters"] = meters
                }
                self.readLapDistance(jobs, index: index + 1, laps: updated, call: call, done: done)
            }
        }
        queries.append(query)
        store.execute(query)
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

    // MARK: - Il battito a riposo e la HRV

    /// The two daily types: HealthKit's HRV is SDNN, which is why the server keeps it apart from Health Connect's RMSSD.
    private func heartDayTypes() -> Set<HKObjectType> {
        var result: Set<HKObjectType> = []
        if let resting = HKQuantityType.quantityType(forIdentifier: .restingHeartRate) { result.insert(resting) }
        if let hrv = HKQuantityType.quantityType(forIdentifier: .heartRateVariabilitySDNN) { result.insert(hrv) }
        if let beats = HKQuantityType.quantityType(forIdentifier: .heartRate) { result.insert(beats) }
        return result
    }

    private func startHeartDayRead(_ call: CAPPluginCall) {
        guard let plan = windows(call),
              let resting = HKQuantityType.quantityType(forIdentifier: .restingHeartRate),
              let hrv = HKQuantityType.quantityType(forIdentifier: .heartRateVariabilitySDNN),
              let beats = HKQuantityType.quantityType(forIdentifier: .heartRate)
            else { call.reject("Invalid read window", "INVALID"); return }
        let asked = askedTypes(call, own: [resting, hrv, beats])
        // The closure is passed by name, not trailing: see the note in startStepRead.
        guard begin(call,
                    confirmed: { [weak self] in
            self?.store.requestAuthorization(toShare: [], read: asked) { [weak self] completed, error in
                DispatchQueue.main.async {
                    guard let self = self, self.pending === call else { return }
                    guard completed, error == nil else { self.cancelRead("PERMISSION"); return }
                    self.readNextHeartDay(plan, index: 0, resting: resting, hrv: hrv, beats: beats, rows: [], call: call)
                }
            }
        }) else { return }
    }

    /// One day at a time, two aggregate averages and, since 15/12, the lowest and highest heart rate of each two hours: no
    /// sample crosses the bridge. A value out of the server's bounds stays out, the other values of the day stay in.
    private func readNextHeartDay(_ windows: [Window], index: Int, resting: HKQuantityType, hrv: HKQuantityType,
                                  beats: HKQuantityType, rows: [JSObject], call: CAPPluginCall) {
        guard pending === call else { return }
        guard trusted(bridge?.webView?.url) else { cancelRead("ORIGIN"); return }
        guard index < windows.count else {
            finish(call, ["version": 1, "provider": "HEALTHKIT", "days": rows])
            return
        }
        let window = windows[index]
        let perMinute = HKUnit.count().unitDivided(by: .minute())
        dayAverage(resting, unit: perMinute, window: window, call: call) { [weak self] bpm in
            self?.dayAverage(hrv, unit: .secondUnit(with: .milli), window: window, call: call) { [weak self] ms in
                self?.dayBands(beats, window: window, call: call) { [weak self] bands in
                    guard let self = self else { return }
                    var next = rows
                    var row = JSObject()
                    if let bpm = bpm, bpm >= 25, bpm <= 130 { row["restingBpm"] = Int(bpm.rounded()) }
                    if let ms = ms, ms >= 1, ms <= 300 { row["hrvMs"] = Int(ms.rounded()) }
                    if let bands = bands { row["bands"] = bands }
                    if row["restingBpm"] != nil || row["hrvMs"] != nil || row["bands"] != nil {
                        row["date"] = window.date
                        next.append(row)
                    }
                    self.readNextHeartDay(windows, index: index + 1, resting: resting, hrv: hrv, beats: beats, rows: next,
                                          call: call)
                }
            }
        }
    }

    /// The lowest and highest heart rate of each two hours of a day from its midnight (15/12, the home's heart tile; the same on
    /// Android): twelve places, a slot with no reading or out of the server's bounds empty. Nil when no slot has one.
    private func dayBands(_ type: HKQuantityType, window: Window, call: CAPPluginCall, then: @escaping ([JSValue]?) -> Void) {
        var interval = DateComponents()
        interval.hour = 2
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end, options: [])
        let query = HKStatisticsCollectionQuery(quantityType: type, quantitySamplePredicate: predicate,
                                                options: [.discreteMin, .discreteMax], anchorDate: window.start,
                                                intervalComponents: interval)
        query.initialResultsHandler = { [weak self] _, collection, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                if let failure = error as NSError?, failure.domain == HKErrorDomain,
                   failure.code == HKError.Code.errorNoData.rawValue {
                    then(nil); return
                }
                guard error == nil, let collection = collection else { self.cancelRead("READ_FAILED"); return }
                let unit = HKUnit.count().unitDivided(by: .minute())
                var slots: [JSValue] = Array(repeating: NSNull() as JSValue, count: 12)
                var any = false
                collection.enumerateStatistics(from: window.start, to: window.end) { statistics, _ in
                    let slot = Int(statistics.startDate.timeIntervalSince(window.start) / 7200)
                    guard (0..<12).contains(slot),
                          let low = self.boundedInt(statistics.minimumQuantity()?.doubleValue(for: unit), 25, 250),
                          let high = self.boundedInt(statistics.maximumQuantity()?.doubleValue(for: unit), 25, 250),
                          low <= high else { return }
                    slots[slot] = ["min": low, "max": high] as JSObject
                    any = true
                }
                then(any ? slots : nil)
            }
        }
        queries.append(query)
        store.execute(query)
    }

    /// The average of a quantity over a window, nil when the day has none (HealthKit may say so with errorNoData).
    private func dayAverage(_ type: HKQuantityType, unit: HKUnit, window: Window, call: CAPPluginCall,
                            then: @escaping (Double?) -> Void) {
        let predicate = HKQuery.predicateForSamples(withStart: window.start, end: window.end,
                                                    options: .strictStartDate)
        let query = HKStatisticsQuery(quantityType: type, quantitySamplePredicate: predicate,
                                      options: .discreteAverage) { [weak self] _, statistics, error in
            DispatchQueue.main.async {
                guard let self = self, self.pending === call else { return }
                if let failure = error as NSError?, failure.domain == HKErrorDomain,
                   failure.code == HKError.Code.errorNoData.rawValue {
                    then(nil); return
                }
                guard error == nil else { self.cancelRead("READ_FAILED"); return }
                let value = statistics?.averageQuantity()?.doubleValue(for: unit)
                then(value.flatMap { $0.isFinite ? $0 : nil })
            }
        }
        queries.append(query)
        store.execute(query)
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
        queries.forEach { store.stop($0) }; queries.removeAll()
        let call = pending; pending = nil
        call?.reject("Health read stopped", code)
    }
}

/// Le notifiche con l'app aperta, e il tocco (27/11). Il tocco apre sempre la chat del sito fidato, mai un indirizzo che
/// arriva con la notifica.
extension MyonoHealthPlugin: NotificationHandlerProtocol {
    /// Only the coach's message is silent with the chat on screen: a flame or a new follower is not in the chat (14/12).
    public func willPresent(notification: UNNotification) -> UNNotificationPresentationOptions {
        let kind = notification.request.content.userInfo["kind"] as? String
        let fromTheCoach = kind == nil || kind == "chat"
        return fromTheCoach && chatOnScreen() ? [] : [.banner, .list, .sound]
    }

    /// The tap opens a fixed page of the trusted origin, chosen by the notification's kind (14/12): a flame its workout, a
    /// new follower «Notifiche», the coach the chat. Never an address from the notification: only a kind word and, for a
    /// flame, the workout's id read as a UUID.
    public func didReceive(response: UNNotificationResponse) {
        let info = response.notification.request.content.userInfo
        let path = MyonoHealthPlugin.pathOfTap(kind: info["kind"] as? String, target: info["target"] as? String)
        DispatchQueue.main.async {
            guard let origin = self.getConfig().getString("origin"), let base = URL(string: origin),
                  base.scheme == "https", let page = URL(string: path, relativeTo: base)?.absoluteURL else { return }
            self.bridge?.webView?.load(URLRequest(url: page))
        }
    }

    /// The path a tap opens: a flame or a workout with a valid id that workout, a plan with a valid id that plan (the
    /// card a coach sends, ready before the server sends it so one build serves both), otherwise «Notifiche»; a follower or
    /// a notice «Notifiche»; anything else the chat.
    static func pathOfTap(kind: String?, target: String?) -> String {
        let id = target.flatMap { UUID(uuidString: $0) }?.uuidString.lowercased()
        switch kind {
        case "flame", "activity":
            guard let id = id else { return "/notifiche" }
            return "/activities/" + id
        case "plan":
            guard let id = id else { return "/notifiche" }
            return "/plans/" + id
        case "follow", "notices":
            return "/notifiche"
        default:
            return "/chat"
        }
    }
}
