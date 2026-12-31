import AVFoundation
import Foundation
import HealthKit
import LocalAuthentication
import RynpaceSharedUI
import Security
import UIKit
import UserNotifications

/// Native iOS implementation of Rynpace's KMP platform bridge:
/// Apple HealthKit, AVFoundation barcode scanner + Open Food Facts URLSession lookup,
/// LocalAuthentication (Face ID / Touch ID / passcode), and iOS Keychain vault storage.
final class IosPlatformBridge: NSObject, RynpacePlatformBridge {
    static let shared = IosPlatformBridge()

    private let healthStore = HKHealthStore()
    private let keychainService = "app.rynpace.ios.vault"

    var capabilities: PlatformCapabilities {
        let hasCamera = AVCaptureDevice.default(for: .video) != nil
        let context = LAContext()
        var authError: NSError?
        let hasAuth = context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &authError)
        return PlatformCapabilities(
            supportsHealthSync: HKHealthStore.isHealthDataAvailable(),
            supportsBarcodeCamera: hasCamera,
            supportsBiometricVault: hasAuth,
            supportsInteractive3D: true,
            platformLabel: "iOS Native (Compose + Apple SDKs)"
        )
    }

    // MARK: - Apple HealthKit Sync

    func requestHealthSync(onResult: @escaping (HealthSyncSummary) -> Void) {
        guard HKHealthStore.isHealthDataAvailable() else {
            DispatchQueue.main.async {
                onResult(
                    HealthSyncSummary(
                        authorized: false,
                        stepsToday: 0,
                        activeCaloriesKcal: 0,
                        sleepHours: 0.0,
                        restingHeartRateBpm: 0,
                        latestWeightKg: 0.0,
                        sourceLabel: "Local device",
                        statusMessage: "Apple Health is unavailable on this device or simulator."
                    )
                )
            }
            return
        }

        var readTypes = Set<HKObjectType>()
        if let steps = HKObjectType.quantityType(forIdentifier: .stepCount) { readTypes.insert(steps) }
        if let activeKcal = HKObjectType.quantityType(forIdentifier: .activeEnergyBurned) { readTypes.insert(activeKcal) }
        if let restingHr = HKObjectType.quantityType(forIdentifier: .restingHeartRate) { readTypes.insert(restingHr) }
        if let weight = HKObjectType.quantityType(forIdentifier: .bodyMass) { readTypes.insert(weight) }
        if let sleep = HKObjectType.categoryType(forIdentifier: .sleepAnalysis) { readTypes.insert(sleep) }

        healthStore.requestAuthorization(toShare: [], read: readTypes) { [weak self] success, error in
            guard let self else { return }
            if !success || error != nil {
                let reason = error?.localizedDescription ?? "Health permission was not granted."
                DispatchQueue.main.async {
                    onResult(
                        HealthSyncSummary(
                            authorized: false,
                            stepsToday: 0,
                            activeCaloriesKcal: 0,
                            sleepHours: 0.0,
                            restingHeartRateBpm: 0,
                            latestWeightKg: 0.0,
                            sourceLabel: "Apple Health",
                            statusMessage: reason
                        )
                    )
                }
                return
            }
            self.fetchHealthSnapshot(onResult: onResult)
        }
    }

    private func fetchHealthSnapshot(onResult: @escaping (HealthSyncSummary) -> Void) {
        let group = DispatchGroup()
        let lock = NSLock()
        var stepsToday: Int32 = 0
        var activeKcal: Int32 = 0
        var sleepHours: Double = 0.0
        var restingHr: Int32 = 0
        var latestWeightKg: Double = 0.0

        let now = Date()
        let startOfDay = Calendar.current.startOfDay(for: now)
        let todayPredicate = HKQuery.predicateForSamples(withStart: startOfDay, end: now, options: .strictStartDate)

        if let stepType = HKQuantityType.quantityType(forIdentifier: .stepCount) {
            group.enter()
            let query = HKStatisticsQuery(quantityType: stepType, quantitySamplePredicate: todayPredicate, options: .cumulativeSum) { _, stats, _ in
                if let value = stats?.sumQuantity()?.doubleValue(for: HKUnit.count()) {
                    lock.lock()
                    stepsToday = Int32(max(0, Int(value.rounded())))
                    lock.unlock()
                }
                group.leave()
            }
            healthStore.execute(query)
        }

        if let kcalType = HKQuantityType.quantityType(forIdentifier: .activeEnergyBurned) {
            group.enter()
            let query = HKStatisticsQuery(quantityType: kcalType, quantitySamplePredicate: todayPredicate, options: .cumulativeSum) { _, stats, _ in
                if let value = stats?.sumQuantity()?.doubleValue(for: HKUnit.kilocalorie()) {
                    lock.lock()
                    activeKcal = Int32(max(0, Int(value.rounded())))
                    lock.unlock()
                }
                group.leave()
            }
            healthStore.execute(query)
        }

        if let hrType = HKQuantityType.quantityType(forIdentifier: .restingHeartRate) {
            group.enter()
            let sort = NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)
            let query = HKSampleQuery(sampleType: hrType, predicate: nil, limit: 1, sortDescriptors: [sort]) { _, samples, _ in
                if let sample = samples?.first as? HKQuantitySample {
                    let bpmUnit = HKUnit.count().unitDivided(by: HKUnit.minute())
                    let bpm = sample.quantity.doubleValue(for: bpmUnit)
                    lock.lock()
                    restingHr = Int32(max(0, Int(bpm.rounded())))
                    lock.unlock()
                }
                group.leave()
            }
            healthStore.execute(query)
        }

        if let weightType = HKQuantityType.quantityType(forIdentifier: .bodyMass) {
            group.enter()
            let sort = NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)
            let query = HKSampleQuery(sampleType: weightType, predicate: nil, limit: 1, sortDescriptors: [sort]) { _, samples, _ in
                if let sample = samples?.first as? HKQuantitySample {
                    let kg = sample.quantity.doubleValue(for: HKUnit.gramUnit(with: .kilo))
                    lock.lock()
                    latestWeightKg = kg
                    lock.unlock()
                }
                group.leave()
            }
            healthStore.execute(query)
        }

        if let sleepType = HKObjectType.categoryType(forIdentifier: .sleepAnalysis) {
            group.enter()
            let windowStart = Calendar.current.date(byAdding: .hour, value: -24, to: now) ?? startOfDay
            let predicate = HKQuery.predicateForSamples(withStart: windowStart, end: now, options: [])
            let query = HKSampleQuery(sampleType: sleepType, predicate: predicate, limit: 64, sortDescriptors: nil) { _, samples, _ in
                let categorySamples = (samples as? [HKCategorySample]) ?? []
                let totalSeconds = categorySamples.reduce(0.0) { partial, sample in
                    if sample.value != HKCategoryValueSleepAnalysis.awake.rawValue &&
                        sample.value != HKCategoryValueSleepAnalysis.inBed.rawValue {
                        return partial + sample.endDate.timeIntervalSince(sample.startDate)
                    }
                    return partial
                }
                if totalSeconds > 0 {
                    lock.lock()
                    sleepHours = totalSeconds / 3600.0
                    lock.unlock()
                }
                group.leave()
            }
            healthStore.execute(query)
        }

        group.notify(queue: .main) {
            onResult(
                HealthSyncSummary(
                    authorized: true,
                    stepsToday: stepsToday,
                    activeCaloriesKcal: activeKcal,
                    sleepHours: sleepHours,
                    restingHeartRateBpm: restingHr,
                    latestWeightKg: latestWeightKg,
                    sourceLabel: "Apple Health",
                    statusMessage: "Synced latest steps, sleep, heart rate, and weight from Apple Health."
                )
            )
        }
    }

    // MARK: - AVFoundation Barcode Scanner + Open Food Facts Lookup

    func launchBarcodeScanner(onResult: @escaping (BarcodeScanOutcome) -> Void) {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            guard AVCaptureDevice.default(for: .video) != nil else {
                onResult(
                    BarcodeLookupCatalog.shared.notFound(
                        barcode: "",
                        reason: "No camera available (iOS Simulator). Enter a barcode below or tap a staple."
                    )
                )
                return
            }

            let status = AVCaptureDevice.authorizationStatus(for: .video)
            switch status {
            case .authorized:
                self.presentScannerModal(onResult: onResult)
            case .notDetermined:
                AVCaptureDevice.requestAccess(for: .video) { granted in
                    DispatchQueue.main.async {
                        if granted {
                            self.presentScannerModal(onResult: onResult)
                        } else {
                            onResult(
                                BarcodeLookupCatalog.shared.notFound(
                                    barcode: "",
                                    reason: "Camera access denied. Enable camera access in Settings or type the barcode."
                                )
                            )
                        }
                    }
                }
            default:
                onResult(
                    BarcodeLookupCatalog.shared.notFound(
                        barcode: "",
                        reason: "Camera access denied in iOS Settings. Enter the barcode manually below."
                    )
                )
            }
        }
    }

    private func presentScannerModal(onResult: @escaping (BarcodeScanOutcome) -> Void) {
        guard let presenter = Self.topViewController() else {
            onResult(
                BarcodeLookupCatalog.shared.notFound(
                    barcode: "",
                    reason: "Unable to open camera sheet right now."
                )
            )
            return
        }

        let scanner = NativeBarcodeScannerViewController { [weak self] scannedCode in
            guard let self else { return }
            guard let code = scannedCode, !code.isEmpty else {
                onResult(BarcodeLookupCatalog.shared.notFound(barcode: "", reason: "Barcode scan cancelled."))
                return
            }
            self.lookupBarcode(barcode: code, onResult: onResult)
        }
        scanner.modalPresentationStyle = .fullScreen
        presenter.present(scanner, animated: true)
    }

    func lookupBarcode(barcode: String, onResult: @escaping (BarcodeScanOutcome) -> Void) {
        let clean = BarcodeLookupCatalog.shared.sanitizeBarcode(raw: barcode)
        if clean.count < 8 {
            DispatchQueue.main.async {
                onResult(
                    BarcodeLookupCatalog.shared.notFound(
                        barcode: clean,
                        reason: "Enter at least 8 digits for an EAN/UPC barcode."
                    )
                )
            }
            return
        }

        if let offline = BarcodeLookupCatalog.shared.lookupOffline(rawBarcode: clean) {
            DispatchQueue.main.async {
                onResult(offline)
            }
            return
        }

        guard let url = URL(string: "https://world.openfoodfacts.org/api/v2/product/\(clean).json?fields=product_name,generic_name,brands,serving_size,nutriments") else {
            DispatchQueue.main.async {
                onResult(BarcodeLookupCatalog.shared.notFound(barcode: clean, reason: "Invalid barcode URL."))
            }
            return
        }

        var request = URLRequest(url: url)
        request.timeoutInterval = 10
        request.setValue("Rynpace-iOS/1.0 (https://rynpace.pages.dev)", forHTTPHeaderField: "User-Agent")

        URLSession.shared.dataTask(with: request) { data, _, error in
            let outcome: BarcodeScanOutcome
            if let error {
                outcome = BarcodeLookupCatalog.shared.notFound(
                    barcode: clean,
                    reason: "Offline or lookup failed: \(error.localizedDescription)"
                )
            } else if let data, let body = String(data: data, encoding: .utf8) {
                outcome = BarcodeLookupCatalog.shared.parseOpenFoodFactsJson(rawBarcode: clean, rawJson: body)
            } else {
                outcome = BarcodeLookupCatalog.shared.notFound(barcode: clean, reason: "Empty nutrition response.")
            }
            DispatchQueue.main.async {
                onResult(outcome)
            }
        }.resume()
    }

    // MARK: - Face ID / Touch ID Vault Lock

    func authenticateVault(reason: String, onResult: @escaping (VaultAuthOutcome) -> Void) {
        let context = LAContext()
        var evalError: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &evalError) else {
            DispatchQueue.main.async {
                onResult(
                    VaultAuthOutcome(
                        authenticated: true,
                        biometryLabel: "Device Unlock",
                        message: "Biometrics not enrolled on this device — unlocked locally."
                    )
                )
            }
            return
        }

        let label: String
        switch context.biometryType {
        case .faceID:
            label = "Face ID"
        case .touchID:
            label = "Touch ID"
        default:
            label = "Device Passcode"
        }

        context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) { success, error in
            DispatchQueue.main.async {
                onResult(
                    VaultAuthOutcome(
                        authenticated: success,
                        biometryLabel: label,
                        message: success
                            ? "Authenticated with \(label)."
                            : (error?.localizedDescription ?? "Authentication cancelled.")
                    )
                )
            }
        }
    }

    // MARK: - iOS Keychain Vault Storage

    func saveVaultSecret(key: String, value: String) -> Bool {
        guard !key.isEmpty, let data = value.data(using: .utf8) else { return false }
        deleteVaultSecret(key: key)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: key,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: data,
        ]
        return SecItemAdd(query as CFDictionary, nil) == errSecSuccess
    }

    func readVaultSecret(key: String) -> String {
        guard !key.isEmpty else { return "" }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: key,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return "" }
        return String(data: data, encoding: .utf8) ?? ""
    }

    func deleteVaultSecret(key: String) {
        guard !key.isEmpty else { return }
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: key,
        ]
        SecItemDelete(query as CFDictionary)
    }

    // MARK: - Native HTTPS / Loopback HTTP POST (BYOK AI Coach)

    func performHttpPost(
        url: String,
        headers: [String: String],
        body: String,
        onResult: @escaping (HttpPostOutcome) -> Void
    ) {
        guard let parsedUrl = URL(string: url),
              let scheme = parsedUrl.scheme?.lowercased(),
              let host = parsedUrl.host?.lowercased() else {
            DispatchQueue.main.async {
                onResult(HttpPostOutcome(statusCode: 0, responseBody: "", errorMessage: "Invalid endpoint URL."))
            }
            return
        }

        let isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
        let isPrivateLanSync = parsedUrl.path.hasPrefix("/api/lan-sync/") && Self.isPrivateLanIpv4(host)
        guard scheme == "https" || (scheme == "http" && (isLoopback || isPrivateLanSync)) else {
            DispatchQueue.main.async {
                onResult(
                    HttpPostOutcome(
                        statusCode: 0,
                        responseBody: "",
                        errorMessage: "Use https:// for remote endpoints (http:// is allowed on localhost or local Wi-Fi sync only)."
                    )
                )
            }
            return
        }

        var request = URLRequest(url: parsedUrl)
        request.httpMethod = "POST"
        request.timeoutInterval = 45
        request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        for (key, value) in headers {
            request.setValue(value, forHTTPHeaderField: key)
        }
        request.httpBody = body.data(using: .utf8)

        URLSession.shared.dataTask(with: request) { data, response, error in
            if let error {
                DispatchQueue.main.async {
                    onResult(
                        HttpPostOutcome(
                            statusCode: 0,
                            responseBody: "",
                            errorMessage: error.localizedDescription
                        )
                    )
                }
                return
            }
            let statusCode = Int32((response as? HTTPURLResponse)?.statusCode ?? 0)
            let maxBytes = 4 * 1024 * 1024
            if let data, data.count > maxBytes {
                DispatchQueue.main.async {
                    onResult(
                        HttpPostOutcome(
                            statusCode: statusCode,
                            responseBody: "",
                            errorMessage: "Response exceeded 4 MiB safety limit."
                        )
                    )
                }
                return
            }
            let responseText = data.flatMap { String(data: $0, encoding: .utf8) } ?? ""
            DispatchQueue.main.async {
                onResult(
                    HttpPostOutcome(
                        statusCode: statusCode,
                        responseBody: responseText,
                        errorMessage: ""
                    )
                )
            }
        }.resume()
    }

    func performHttpGet(
        url: String,
        headers: [String: String],
        onResult: @escaping (HttpPostOutcome) -> Void
    ) {
        guard let parsedUrl = URL(string: url),
              let scheme = parsedUrl.scheme?.lowercased(),
              let host = parsedUrl.host?.lowercased() else {
            DispatchQueue.main.async {
                onResult(HttpPostOutcome(statusCode: 0, responseBody: "", errorMessage: "Invalid endpoint URL."))
            }
            return
        }

        let isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
        let isPrivateLan = Self.isPrivateLanIpv4(host)
        guard scheme == "https" || (scheme == "http" && (isLoopback || isPrivateLan)) else {
            DispatchQueue.main.async {
                onResult(
                    HttpPostOutcome(
                        statusCode: 0,
                        responseBody: "",
                        errorMessage: "Use https:// for remote URLs (http:// is allowed on localhost or local Wi-Fi only)."
                    )
                )
            }
            return
        }

        var request = URLRequest(url: parsedUrl)
        request.httpMethod = "GET"
        request.timeoutInterval = 20
        for (key, value) in headers {
            request.setValue(value, forHTTPHeaderField: key)
        }

        URLSession.shared.dataTask(with: request) { data, response, error in
            if let error {
                DispatchQueue.main.async {
                    onResult(HttpPostOutcome(statusCode: 0, responseBody: "", errorMessage: error.localizedDescription))
                }
                return
            }
            let statusCode = Int32((response as? HTTPURLResponse)?.statusCode ?? 0)
            let maxBytes = 4 * 1024 * 1024
            if let data, data.count > maxBytes {
                DispatchQueue.main.async {
                    onResult(HttpPostOutcome(statusCode: statusCode, responseBody: "", errorMessage: "Response exceeded 4 MiB safety limit."))
                }
                return
            }
            let responseText = data.flatMap { String(data: $0, encoding: .utf8) } ?? ""
            DispatchQueue.main.async {
                onResult(HttpPostOutcome(statusCode: statusCode, responseBody: responseText, errorMessage: ""))
            }
        }.resume()
    }

    // MARK: - Native iOS Rest Timer Background Notifications

    private let restNotificationIdentifier = "app.rynpace.ios.rest_timer"

    func scheduleRestTimerAlert(seconds: Int32, exerciseName: String) {
        let clampedSeconds = max(1, Int(seconds))
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [restNotificationIdentifier])
        center.requestAuthorization(options: [.alert, .sound]) { [restNotificationIdentifier] granted, _ in
            guard granted else { return }
            let content = UNMutableNotificationContent()
            content.title = "Rest complete — next set"
            content.body = exerciseName.isEmpty
                ? "Your recovery timer finished. Time to lift."
                : "Ready for your next set of \(exerciseName)."
            content.sound = .default
            let trigger = UNTimeIntervalNotificationTrigger(
                timeInterval: TimeInterval(clampedSeconds),
                repeats: false
            )
            let request = UNNotificationRequest(
                identifier: restNotificationIdentifier,
                content: content,
                trigger: trigger
            )
            center.add(request, withCompletionHandler: nil)
        }
    }

    func cancelRestTimerAlert() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [restNotificationIdentifier])
    }

    private static func isPrivateLanIpv4(_ host: String) -> Bool {
        let parts = host.split(separator: ".").compactMap { Int($0) }
        guard parts.count == 4, parts.allSatisfy({ $0 >= 0 && $0 <= 255 }) else { return false }
        if parts[0] == 10 { return true }
        if parts[0] == 192 && parts[1] == 168 { return true }
        if parts[0] == 172 && (16...31).contains(parts[1]) { return true }
        return false
    }

    private static func topViewController() -> UIViewController? {
        let root = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }
            .first(where: { $0.isKeyWindow })?
            .rootViewController
        var current = root
        while let presented = current?.presentedViewController {
            current = presented
        }
        return current
    }
}

/// Full-screen AVFoundation barcode scanner controller for physical iPhones/iPads.
private final class NativeBarcodeScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let onComplete: (String?) -> Void
    private var captureSession: AVCaptureSession?
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var hasCompleted = false

    init(onComplete: @escaping (String?) -> Void) {
        self.onComplete = onComplete
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) is not supported")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        setupSession()
        setupOverlay()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if captureSession?.isRunning == true {
            captureSession?.stopRunning()
        }
    }

    private func setupSession() {
        let session = AVCaptureSession()
        guard let device = AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else {
            finish(with: nil)
            return
        }
        session.addInput(input)

        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            finish(with: nil)
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: DispatchQueue.main)
        output.metadataObjectTypes = [.ean13, .ean8, .upce, .code128, .qr]

        let layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspectFill
        layer.frame = view.bounds
        view.layer.addSublayer(layer)

        self.captureSession = session
        self.previewLayer = layer
        DispatchQueue.global(qos: .userInitiated).async {
            session.startRunning()
        }
    }

    private func setupOverlay() {
        var cfg = UIButton.Configuration.filled()
        cfg.title = "Cancel"
        cfg.baseBackgroundColor = UIColor(white: 0.1, alpha: 0.78)
        cfg.baseForegroundColor = .white
        cfg.cornerStyle = .medium
        cfg.contentInsets = NSDirectionalEdgeInsets(top: 10, leading: 18, bottom: 10, trailing: 18)
        let cancelBtn = UIButton(configuration: cfg)
        cancelBtn.translatesAutoresizingMaskIntoConstraints = false
        cancelBtn.addTarget(self, action: #selector(cancelTapped), for: .touchUpInside)

        let hint = UILabel()
        hint.text = "Align food barcode inside frame"
        hint.textColor = .white
        hint.font = .systemFont(ofSize: 15, weight: .semibold)
        hint.textAlignment = .center
        hint.backgroundColor = UIColor(white: 0.08, alpha: 0.72)
        hint.layer.cornerRadius = 10
        hint.clipsToBounds = true
        hint.translatesAutoresizingMaskIntoConstraints = false

        view.addSubview(cancelBtn)
        view.addSubview(hint)

        NSLayoutConstraint.activate([
            cancelBtn.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 16),
            cancelBtn.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -16),
            hint.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -32),
            hint.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            hint.widthAnchor.constraint(greaterThanOrEqualToConstant: 260),
            hint.heightAnchor.constraint(equalToConstant: 40),
        ])
    }

    @objc private func cancelTapped() {
        finish(with: nil)
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard let readable = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let code = readable.stringValue,
              !code.isEmpty else { return }
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        finish(with: code)
    }

    private func finish(with code: String?) {
        guard !hasCompleted else { return }
        hasCompleted = true
        captureSession?.stopRunning()
        dismiss(animated: true) { [onComplete] in
            onComplete(code)
        }
    }
}
