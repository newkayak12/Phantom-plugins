// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// The empty iOS app that hosts SwiftUI previews of a Swift package; the inserted agent replaces its root view.
import UIKit

final class PhantomPreviewHostDelegate: UIResponder, UIApplicationDelegate {
  var window: UIWindow?

  func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
    let window = UIWindow(frame: UIScreen.main.bounds)
    let root = UIViewController()
    root.view.backgroundColor = .systemBackground
    window.rootViewController = root
    window.makeKeyAndVisible()
    self.window = window
    return true
  }
}

UIApplicationMain(CommandLine.argc, CommandLine.unsafeArgv, nil, NSStringFromClass(PhantomPreviewHostDelegate.self))
