// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// The empty iOS app that hosts SwiftUI previews of a Swift package; the inserted agent replaces its root view.
import UIKit

final class PhantomPreviewHostDelegate: UIResponder, UIApplicationDelegate {}

@objc(PhantomPreviewSceneDelegate)
final class PhantomPreviewSceneDelegate: UIResponder, UIWindowSceneDelegate {
  var window: UIWindow?

  func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
    guard let windowScene = scene as? UIWindowScene else { return }
    let window = UIWindow(windowScene: windowScene)
    let root = UIViewController()
    root.view.backgroundColor = .systemBackground
    window.rootViewController = root
    window.makeKeyAndVisible()
    self.window = window
  }
}

UIApplicationMain(CommandLine.argc, CommandLine.unsafeArgv, nil, NSStringFromClass(PhantomPreviewHostDelegate.self))
