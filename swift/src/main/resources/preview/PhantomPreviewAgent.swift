// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// Phantom's SwiftUI preview agent, inserted into the preview host app with DYLD_INSERT_LIBRARIES. It polls the
// command file in $PHANTOM_PREVIEW_DIR and writes "<seq>\tok" or "<seq>\terror\t<message>" into the status file.
// Commands (tab-separated, after the sequence number):
//   load <dylib> <symbol>     dlopen the preview library and show the view controller its C function returns
//   show <symbol>             another preview of the loaded library
//   tap <x> <y>               activate the accessibility element at a screenshot pixel, as VoiceOver's double tap does
//   scroll <x> <y> <dx> <dy>  scroll the scroll view under a screenshot pixel by dx, dy pixels
// Only public API: UIKit has no public way to synthesize touches.
import Darwin
import UIKit

private var lastSeq = ""
private var library: UnsafeMutableRawPointer?
private var timer: Timer?

@_cdecl("phantom_preview_agent_start")
public func phantomPreviewAgentStart() {
  guard let dir = ProcessInfo.processInfo.environment["PHANTOM_PREVIEW_DIR"] else { return }
  DispatchQueue.main.async {
    timer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { _ in
      MainActor.assumeIsolated { poll(dir) }
    }
  }
}

@MainActor
private func poll(_ dir: String) {
  guard let text = try? String(contentsOfFile: dir + "/command", encoding: .utf8) else { return }
  let words = text.trimmingCharacters(in: .whitespacesAndNewlines).components(separatedBy: "\t")
  guard words.count >= 2, words[0] != lastSeq else { return }
  lastSeq = words[0]
  let answer = run(Array(words.dropFirst()))
  try? (words[0] + "\t" + answer).write(toFile: dir + "/status", atomically: true, encoding: .utf8)
}

@MainActor
private func run(_ words: [String]) -> String {
  switch (words[0], words.count) {
  case ("load", 3):
    guard let handle = dlopen(words[1], RTLD_NOW) else { return "error\t" + String(cString: dlerror()) }
    library = handle
    return show(words[2])
  case ("show", 2):
    return show(words[1])
  case ("tap", 3):
    return tap(point(words[1], words[2]))
  case ("scroll", 5):
    return scroll(point(words[1], words[2]), point(words[3], words[4]))
  default:
    return "error\tunknown command " + words[0]
  }
}

@MainActor
private func point(_ x: String, _ y: String) -> CGPoint {
  let scale = UIScreen.main.scale
  return CGPoint(x: CGFloat(Double(x) ?? 0) / scale, y: CGFloat(Double(y) ?? 0) / scale)
}

@MainActor
private var window: UIWindow? {
  let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
  return windows.first(where: \.isKeyWindow) ?? windows.first ?? UIApplication.shared.delegate?.window ?? nil
}

@MainActor
private func show(_ symbol: String) -> String {
  guard let library, let function = dlsym(library, symbol) else { return "error\tno preview " + symbol }
  guard let window else { return "error\tthe app has no window" }
  typealias Make = @convention(c) () -> UnsafeMutableRawPointer
  let controller = Unmanaged<UIViewController>.fromOpaque(unsafeBitCast(function, to: Make.self)()).takeRetainedValue()
  window.rootViewController = controller
  window.makeKeyAndVisible()
  return "ok"
}

@MainActor
private func tap(_ point: CGPoint) -> String {
  guard let window else { return "error\tthe app has no window" }
  var best: NSObject?
  var bestArea = CGFloat.infinity
  func visit(_ object: NSObject, _ depth: Int) {
    guard depth < 64 else { return }
    if let view = object as? UIView, view.isHidden || view.alpha == 0 { return }
    let frame = object.accessibilityFrame
    if object.isAccessibilityElement, frame.contains(point), frame.width * frame.height < bestArea {
      best = object
      bestArea = frame.width * frame.height
    }
    let subviews: [Any] = (object as? UIView)?.subviews ?? []
    for child in (object.accessibilityElements ?? []) + subviews {
      if let child = child as? NSObject { visit(child, depth + 1) }
    }
  }
  visit(window, 0)
  if let best, best.accessibilityActivate() { return "ok" }
  var view = window.hitTest(window.convert(point, from: nil), with: nil)
  while let current = view {
    if let control = current as? UIControl {
      control.sendActions(for: .touchUpInside)
      return "ok"
    }
    view = current.superview
  }
  return "error\tnothing to tap"
}

@MainActor
private func scroll(_ point: CGPoint, _ delta: CGPoint) -> String {
  guard let window else { return "error\tthe app has no window" }
  var view = window.hitTest(window.convert(point, from: nil), with: nil)
  while let current = view, !(current is UIScrollView) { view = current.superview }
  guard let scrollView = view as? UIScrollView else { return "error\tno scroll view" }
  let inset = scrollView.adjustedContentInset
  let maxX = max(-inset.left, scrollView.contentSize.width - scrollView.bounds.width + inset.right)
  let maxY = max(-inset.top, scrollView.contentSize.height - scrollView.bounds.height + inset.bottom)
  let offset = scrollView.contentOffset
  scrollView.setContentOffset(
    CGPoint(x: min(max(offset.x + delta.x, -inset.left), maxX), y: min(max(offset.y + delta.y, -inset.top), maxY)),
    animated: false
  )
  return "ok"
}
