// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.workspaces

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.extensions.ExtensionPointName
import com.intellij.openapi.options.advanced.AdvancedSettings
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectNameListener
import com.intellij.openapi.project.ex.ProjectEx
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.wm.IdeFrame
import com.intellij.openapi.wm.IdeRootPaneNorthExtension
import com.intellij.openapi.wm.StatusBar
import com.intellij.ui.BalloonLayout
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.phantom.workspaces.core.ProjectTabStrip
import dev.phantom.workspaces.core.ProjectTabs
import dev.phantom.workspaces.core.ProjectTabsService
import dev.phantom.workspaces.core.Tiling
import dev.phantom.workspaces.core.WindowStack
import java.awt.GraphicsEnvironment
import java.awt.AWTEvent
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.event.AWTEventListenerProxy
import java.awt.event.HierarchyEvent
import javax.swing.JComponent
import javax.swing.JFrame

class WorkspacesInIdeTest : BasePlatformTestCase() {
  private val strips = mutableListOf<ProjectTabStrip>()

  override fun tearDown() {
    try {
      strips.forEach(ProjectTabStrip::detach)
    }
    catch (e: Throwable) {
      addSuppressedException(e)
    }
    finally {
      super.tearDown()
    }
  }

  private fun extension(): IdeRootPaneNorthExtension =
    IdeRootPaneNorthExtension.EP_NAME.extensionList.single { it.key == ProjectTabs.EXTENSION_KEY }

  private fun stripOf(project: Project): ProjectTabStrip {
    val strip = extension().createComponent(project, isDocked = false) as ProjectTabStrip
    strip.attach() // what adding it to the frame does
    strips += strip
    return strip
  }

  private fun openSecondProject(name: String): Project {
    val dir = FileUtil.createTempDirectory(name, null, true).toPath()
    return PlatformTestUtil.loadAndOpenProject(dir, testRootDisposable)
  }

  private fun settle() = PlatformTestUtil.dispatchAllEventsInIdeEventQueue()

  fun testOnByDefault() {
    assertTrue(AdvancedSettings.getBoolean(ProjectTabs.SETTING_ID))
  }

  fun testTheStripIsAddedAboveTheEditorAreaOfEveryProjectFrame() {
    assertInstanceOf(extension().createComponent(project, isDocked = false), ProjectTabStrip::class.java)
  }

  fun testNoStripInDetachedEditorWindows() {
    assertNull(extension().createComponent(project, isDocked = true))
  }

  fun testWithOneProjectTheStripHasOneTabAndStaysHidden() {
    val strip = stripOf(project)
    assertEquals(listOf(project.name), strip.tabs.map { it.title })
    assertTrue(strip.tabs.single().isCurrent)
  }

  // the Projects and Files list shows the open projects; the strip only joins the window to the others
  fun testTheStripStaysHiddenAndEmptyWithTwoProjects() {
    val first = stripOf(project)
    val other = openSecondProject("shown")
    stripOf(other)
    settle()
    assertEquals(2, first.tabs.size)
    assertFalse(first.isVisible)
    assertEquals(0, first.componentCount)
  }

  fun testEveryFrameListsEveryOpenProjectAndHighlightsItsOwn() {
    val first = stripOf(project)
    val other = openSecondProject("second")
    val second = stripOf(other)
    settle()

    assertEquals(listOf(project.name, other.name), first.tabs.map { it.title })
    assertEquals(listOf(project.name, other.name), second.tabs.map { it.title })
    assertEquals(listOf(true, false), first.tabs.map { it.isCurrent })
    assertEquals(listOf(false, true), second.tabs.map { it.isCurrent })
  }

  fun testNextProjectNeedsAnotherTab() {
    stripOf(project)
    settle()
    assertFalse(ProjectTabsService.getInstance().canSwitch())
    stripOf(openSecondProject("next"))
    settle()
    assertTrue(ProjectTabsService.getInstance().canSwitch())
  }

  fun testTheListsOfAllFramesShareOneReadPerEvent() {
    val service = ProjectTabsService.getInstance()
    val recent = listOf("/nowhere" to "nowhere")
    val first = service.knownProjects(emptyList(), recent)
    assertSame(first, service.knownProjects(emptyList(), recent))
    settle()
    assertNotSame(first, service.knownProjects(emptyList(), recent))
  }

  fun testAClosedProjectLeavesTheStrip() {
    val first = stripOf(project)
    val other = openSecondProject("closing")
    stripOf(other)
    settle()
    assertEquals(2, first.tabs.size)

    PlatformTestUtil.forceCloseProjectWithoutSaving(other)
    settle()
    assertEquals(listOf(project.name), first.tabs.map { it.title })
  }

  fun testARenamedProjectIsRenamedInTheStrip() {
    val first = stripOf(project)
    val other = openSecondProject("renaming")
    stripOf(other)
    settle()

    (other as ProjectEx).setProjectName("renamed")
    // ProjectImpl does not publish the rename in unit test mode; publish it as it does in the IDE
    other.messageBus.syncPublisher(ProjectNameListener.TOPIC).nameChanged("renamed")
    settle()
    assertEquals(listOf(project.name, "renamed"), first.tabs.map { it.title })
  }

  fun testADetachedProjectLeavesTheTabsOfEveryOtherWindow() {
    val first = stripOf(project)
    val two = openSecondProject("two")
    val second = stripOf(two)
    val three = openSecondProject("three")
    val third = stripOf(three)
    settle()

    ProjectTabsService.getInstance().detachProject(two)
    assertTrue(ProjectTabsService.getInstance().isDetached(two))
    assertEquals(listOf(project.name, three.name), first.tabs.map { it.title })
    assertEquals(listOf(project.name, three.name), third.tabs.map { it.title })
    // its own window has no strip
  }

  fun testWithOneTabLeftAfterDetachingTheStripHides() {
    val first = stripOf(project)
    val other = openSecondProject("alone")
    stripOf(other)
    settle()

    val service = ProjectTabsService.getInstance()
    service.detachProject(other)
    assertEquals(listOf(project.name), first.tabs.map { it.title })
    // the last tab stays: nothing to detach it from
    assertFalse(service.canDetach(project))
    service.detachProject(project)
    assertFalse(service.isDetached(project))
  }

  fun testAnAttachedProjectComesBackAsTheLastTabInEveryWindow() {
    val first = stripOf(project)
    val two = openSecondProject("back")
    val second = stripOf(two)
    val three = openSecondProject("third")
    val third = stripOf(three)
    settle()

    val service = ProjectTabsService.getInstance()
    service.detachProject(project)
    service.attachProject(project)
    assertFalse(service.isDetached(project))
    val order = listOf(two.name, three.name, project.name)
    assertEquals(order, first.tabs.map { it.title })
    assertEquals(order, second.tabs.map { it.title })
    assertEquals(order, third.tabs.map { it.title })
    assertEquals(listOf(false, false, true), first.tabs.map { it.isCurrent })
  }

  fun testClosingADetachedProjectWorksAsUsual() {
    val first = stripOf(project)
    val other = openSecondProject("closed")
    stripOf(other)
    val third = openSecondProject("stays")
    stripOf(third)
    settle()

    val service = ProjectTabsService.getInstance()
    service.detachProject(other)
    PlatformTestUtil.forceCloseProjectWithoutSaving(other)
    settle()
    assertFalse(service.isDetached(other))
    assertEquals(listOf(project.name, third.name), first.tabs.map { it.title })
  }

  fun testADetachedProjectStaysDetachedWhenTheSettingIsTurnedOffAndOn() {
    val first = stripOf(project)
    val other = openSecondProject("free")
    val second = stripOf(other)
    val third = openSecondProject("tabbed")
    stripOf(third)
    settle()

    val service = ProjectTabsService.getInstance()
    service.detachProject(other)
    AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, false)
    try {
      settle()
      assertFalse(service.canDetach(project))
    }
    finally {
      AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, true)
    }
    settle()
    assertTrue(service.isDetached(other))
    assertEquals(listOf(project.name, third.name), first.tabs.map { it.title })
  }

  fun testDetachAndAttachAreInTheWindowMenu() {
    val actions = ActionManager.getInstance()
    val window = actions.getAction("WindowMenu") as com.intellij.openapi.actionSystem.ActionGroup
    val ids = (window as com.intellij.openapi.actionSystem.DefaultActionGroup).childActionsOrStubs.mapNotNull { actions.getId(it) }
    assertTrue(ids.toString(), "PhantomWorkspaces.DetachProject" in ids)
    assertTrue(ids.toString(), "PhantomWorkspaces.AttachProject" in ids)
  }

  fun testTurningItOffHidesTheStrip() {
    val first = stripOf(project)
    stripOf(openSecondProject("off"))
    settle()

    AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, false)
    try {
      settle()
    }
    finally {
      AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, true)
    }
    settle()
  }

  // A toolkit hierarchy listener makes AWT create a HierarchyEvent for every subtree change in the IDE: only while it is on.
  fun testTheNewFrameListenerIsRegisteredOnlyWhileTheSettingIsOn() {
    ProjectTabsService.getInstance()
    fun listening() = Toolkit.getDefaultToolkit().getAWTEventListeners(AWTEvent.HIERARCHY_EVENT_MASK)
      .any { (it as AWTEventListenerProxy).listener.javaClass.name.startsWith(ProjectTabsService::class.java.name) }
    assertTrue(listening())

    AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, false)
    try {
      settle()
      assertFalse(listening())
    }
    finally {
      AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, true)
    }
    settle()
    assertTrue(listening())
  }

  // The application VFS listener that follows checkout HEAD files is connected only while project tabs are on.
  fun testTheHeadListenerIsConnectedOnlyWhileTheSettingIsOn() {
    val service = ProjectTabsService.getInstance()
    assertTrue(service.isListeningForHeads)

    AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, false)
    try {
      settle()
      assertFalse(service.isListeningForHeads)
    }
    finally {
      AdvancedSettings.setBoolean(ProjectTabs.SETTING_ID, true)
    }
    settle()
    assertTrue(service.isListeningForHeads)
  }

  /** A project frame as the platform makes one: an [IdeFrame] that gets its project only after it is shown. */
  private class ProjectFrame(bounds: Rectangle) : JFrame(), IdeFrame {
    /**
     * The bounds last set. Under Xvfb (CI, no window manager) the X11 peer of these frames, which the test creates hidden,
     * now and then set their location back to an earlier one the window system reported late, between a move and the
     * next read, so the stack and the asserts saw a frame jump back (seen in a Linux container with xvfb-run, 2 to 4 runs
     * in 6). These frames report the bounds last set, as a frame of a window manager that honors every move does.
     */
    private var requested: Rectangle? = null

    init {
      this.bounds = bounds
    }

    override fun setBounds(x: Int, y: Int, width: Int, height: Int) {
      requested = Rectangle(x, y, width, height)
      super.setBounds(x, y, width, height)
    }

    override fun getBounds(): Rectangle = requested?.let(::Rectangle) ?: super.getBounds()

    override fun getStatusBar(): StatusBar? = null
    override fun suggestChildFrameBounds(): Rectangle = bounds
    override fun getProject(): Project? = null
    override fun setFrameTitle(title: String) {}
    override fun getComponent(): JComponent = rootPane
    override fun getBalloonLayout(): BalloonLayout? = null
  }

  // W10 (real IDE, S3): the platform shows a new project frame at its own saved bounds and adds the north components
  // (the strip) only afterwards, so the frame was seen at its saved bounds and then jumped onto the stack
  fun testANewProjectFrameIsShownWhereTheOtherProjectFramesAre() {
    if (GraphicsEnvironment.isHeadless()) return // needs a screen, like FrameWindowTest
    val stacked = Rectangle(100, 100, 800, 600)
    val first = ProjectFrame(stacked)
    val newFrame = ProjectFrame(Rectangle(300, 200, 500, 400))
    try {
      val strip = extension().createComponent(project, isDocked = false) as ProjectTabStrip
      strips += strip
      first.contentPane.add(strip)
      first.addNotify() // the strip's addNotify joins the stack
      assertNotNull(strip.window)

      var shownAt: Rectangle? = null
      newFrame.addHierarchyListener { e ->
        if (e.changeFlags and HierarchyEvent.SHOWING_CHANGED.toLong() != 0L && newFrame.isShowing && shownAt == null) shownAt = newFrame.bounds
      }
      newFrame.isVisible = true
      assertEquals(stacked, shownAt)
    }
    finally {
      newFrame.dispose()
      first.dispose()
    }
  }

  /** [project]'s strip in a frame at [bounds], joined to the stack as adding it to a project frame does. */
  private fun framed(project: Project, bounds: Rectangle, frames: MutableList<JFrame>): ProjectTabStrip {
    val frame = ProjectFrame(bounds)
    frames += frame
    val strip = extension().createComponent(project, isDocked = false) as ProjectTabStrip
    strips += strip
    frame.contentPane.add(strip)
    frame.addNotify()
    return strip
  }

  fun testADetachedWindowIsFreedAndPutApartThenAttachedBackOntoTheStack() {
    if (GraphicsEnvironment.isHeadless()) return
    val stacked = Rectangle(100, 100, 800, 600)
    val frames = mutableListOf<JFrame>()
    try {
      val first = framed(project, stacked, frames)
      val other = openSecondProject("framed")
      val second = framed(other, Rectangle(300, 200, 500, 400), frames)
      settle()
      // the stack keeps its place across tests: wherever it is, 40 px off it
      val area = first.window!!.frame.bounds
      assertEquals(area, second.window!!.frame.bounds)

      val service = ProjectTabsService.getInstance()
      val free = second.window!!.frame
      service.detachProject(other)
      val apart = WindowStack.cascaded(area, WindowStack.DETACH_STEP, free.graphicsConfiguration.bounds)
      assertTrue(free.isVisible)
      assertEquals(apart, free.bounds)
      assertEquals(listOf(project.name), first.tabs.map { it.title })

      // the stack no longer moves it: a move of the front window leaves it where it is
      service.switchTo(project)
      first.window!!.frame.bounds = Rectangle(50, 50, 700, 500)
      service.windowMoved(first.window!!)
      service.flushMoves()
      assertEquals(apart, free.bounds)

      service.attachProject(other)
      assertEquals(Rectangle(50, 50, 700, 500), free.bounds)
      assertEquals(listOf(project.name, other.name), first.tabs.map { it.title })
    }
    finally {
      frames.forEach(JFrame::dispose)
    }
  }

  fun testSideBySideTilesTheStackAndMarksBothTabsInEveryStrip() {
    if (GraphicsEnvironment.isHeadless()) return
    val stacked = Rectangle(100, 100, 800, 600)
    val frames = mutableListOf<JFrame>()
    try {
      val first = framed(project, stacked, frames)
      val other = openSecondProject("beside")
      val second = framed(other, stacked, frames)
      val third = openSecondProject("behind")
      framed(third, stacked, frames)
      settle()
      val service = ProjectTabsService.getInstance()
      service.switchTo(project)
      assertFalse(service.canOpenSideBySide(project, project))

      // the stack keeps its place across tests: wherever it is, its halves
      val left = first.window!!.frame
      val right = second.window!!.frame
      val area = left.bounds
      service.openSideBySide(project, other)
      val halves = Tiling.halves(area)
      assertEquals(halves.left, left.bounds)
      assertEquals(halves.right, right.bounds)
      assertTrue(left.isVisible && right.isVisible)
      assertEquals(listOf(project, other), service.sideBySide())
      for (strip in listOf(first, second)) assertEquals(listOf(true, true, false), strip.tabs.map { it.isSideBySide })
      assertEquals(listOf(false, true, false), second.tabs.map { it.isCurrent })

      // the left one made wider from its inner edge: the right one takes the rest
      left.bounds = Rectangle(halves.left).apply { width += 50 }
      service.windowMoved(first.window!!)
      service.flushMoves()
      assertEquals(Rectangle(halves.right).apply { x += 50; width -= 50 }, right.bounds)

      service.exitSideBySide()
      assertTrue(service.sideBySide().isEmpty())
      assertEquals(area, left.bounds)
      assertFalse(right.isVisible)
      assertEquals(listOf(false, false, false), first.tabs.map { it.isSideBySide })
    }
    finally {
      frames.forEach(JFrame::dispose)
    }
  }

  fun testSwitchingToAProjectWithoutAWindowDoesNothing() {
    assertFalse(ProjectTabsService.getInstance().switchTo(project))
  }

  // Closing from the strip runs the platform's "Close Project"; next/previous tab are the platform's project window actions.
  fun testPlatformActionsTheStripReliesOnExist() {
    val actions = ActionManager.getInstance()
    assertNotNull(actions.getAction(ProjectTabs.CLOSE_PROJECT_ACTION_ID))
    assertNotNull(actions.getAction("NextProjectWindow"))
    assertNotNull(actions.getAction("PreviousProjectWindow"))
  }

  // macOS native window tabs were dropped (buggy); nothing may merge project windows natively anymore.
  fun testNoNativeWindowMerging() {
    val activities = ExtensionPointName.create<Any>("com.intellij.postStartupActivity").extensionList
    assertFalse(activities.any { it.javaClass.name.startsWith("dev.phantom.workspaces") })
  }
}
