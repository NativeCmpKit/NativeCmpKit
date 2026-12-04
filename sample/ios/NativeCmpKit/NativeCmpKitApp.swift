//
//  NativeCmpKitApp.swift
//  NativeCmpKit
//
//  Created by Mohamed Ben Rejeb on 2/8/2023.
//

import SwiftUI
import UIKit
import CryptoKit
import NativeCmpKit

@main
struct NativeCmpKitApp: App {
    @UIApplicationDelegateAdaptor(PhysicalVerificationAppDelegate.self) private var appDelegate

    var body: some Scene {
        WindowGroup {
            ComposeView()
                .ignoresSafeArea()
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        return Main_iosKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // Updates the state of the specified view controller with new information from SwiftUI.
    }
}

// A passive observer: registration is initiated ONLY by the production permission API.
final class PhysicalVerificationAppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        let variant = Bundle.main.object(forInfoDictionaryKey: "NCKPhysicalApnsVariant") as? String ?? "Unknown"
        PhysicalApnsBridge.shared.configure(variant: variant)
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        // The raw token never crosses into Kotlin, the logger, clipboard, or export.
        let length = Int32(deviceToken.count)
        let prefix = SHA256.hash(data: deviceToken).prefix(6).map { String(format: "%02x", $0) }.joined()
        let wasMain = Thread.isMainThread
        let timestamp = ISO8601DateFormatter().string(from: Date())
        onMain {
            PhysicalApnsBridge.shared.registered(byteLength: length, sha256Prefix: prefix,
                                                wasMainThread: wasMain, timestamp: timestamp)
        }
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        let native = error as NSError
        let domain = redactTokenLikeData(native.domain)
        let code = Int64(native.code)
        // Do not interpolate NSError/userInfo; only a scrubbed description is forwarded.
        let description = redactTokenLikeData(native.localizedDescription)
        let wasMain = Thread.isMainThread
        let timestamp = ISO8601DateFormatter().string(from: Date())
        onMain {
            PhysicalApnsBridge.shared.failed(domain: domain, code: code, description: description,
                                            wasMainThread: wasMain, timestamp: timestamp)
        }
    }

    private func onMain(_ operation: @escaping () -> Void) {
        if Thread.isMainThread { operation() } else { DispatchQueue.main.async(execute: operation) }
    }

    private func redactTokenLikeData(_ value: String) -> String {
        value.replacingOccurrences(of: "(?i)(?<![a-z0-9])(?:[0-9a-f]{2}[ :\\-]?){16,}(?![a-z0-9])",
                                   with: "[redacted-token-like-data]", options: .regularExpression)
    }
}
