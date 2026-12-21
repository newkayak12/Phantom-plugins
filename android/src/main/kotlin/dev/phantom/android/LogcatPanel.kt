// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.android

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Key
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.event.DocumentEvent

/**
 * Streams `adb logcat -v threadtime` of the device selected in the Devices tab. A package name narrows it to the app's
 * process (resolved once with `pidof`, so after the app restarts, Start again); level and text filter what is shown.
 */
class LogcatPanel(private val project: Project, private val device: () -> AdbDevice?) : Disposable {
  private val packageField = JBTextField(PACKAGE_COLUMNS)
  private val levelBox = ComboBox(LogcatFilter.LEVELS.map(Char::toString).toTypedArray())
  private val textField = JBTextField(TEXT_COLUMNS)
  private val output = JBTextArea().apply { isEditable = false }
  private val status = JBLabel()
  private val lines = ArrayDeque<LogcatLine>()
  private var filter = LogcatFilter()
  private var handler: OSProcessHandler? = null
  val component = JPanel(BorderLayout())

  init {
    val bar = JPanel(FlowLayout(FlowLayout.LEFT))
    bar.add(JBLabel(AndroidBundle.message("logcat.package")))
    bar.add(packageField)
    bar.add(JBLabel(AndroidBundle.message("logcat.level")))
    bar.add(levelBox)
    bar.add(JBLabel(AndroidBundle.message("logcat.text")))
    bar.add(textField)
    bar.add(JButton(AndroidBundle.message("action.logcat.start")).apply { addActionListener { start() } })
    bar.add(JButton(AndroidBundle.message("action.logcat.stop")).apply { addActionListener { stop() } })
    bar.add(
      JButton(AndroidBundle.message("action.logcat.clear")).apply {
        addActionListener {
          lines.clear()
          output.text = ""
        }
      },
    )
    bar.add(status)
    levelBox.addActionListener { refilter() }
    textField.document.addDocumentListener(object : DocumentAdapter() {
      override fun textChanged(e: DocumentEvent) = refilter()
    })
    component.add(bar, BorderLayout.NORTH)
    component.add(JBScrollPane(output), BorderLayout.CENTER)
  }

  private fun start() {
    stop()
    val serial = device()?.serial
    if (serial == null) {
      status.text = AndroidBundle.message("status.no.device")
      return
    }
    val packageName = packageField.text.trim()
    ApplicationManager.getApplication().executeOnPooledThread {
      val sdk = AndroidSettings.sdk(project) ?: return@executeOnPooledThread ui { status.text = AndroidBundle.message("status.no.sdk") }
      val adb = AndroidSdk.adb(sdk)
      val pid = packageName.takeIf { it.isNotEmpty() }?.let {
        SdkTools.run(adb, "-s", serial, "shell", "pidof", "-s", it).stdout.trim().toIntOrNull()
          ?: return@executeOnPooledThread ui { status.text = AndroidBundle.message("status.not.running", it) }
      }
      val process = OSProcessHandler(GeneralCommandLine(adb.toString(), "-s", serial, "logcat", "-v", "threadtime", "-T", BACKLOG))
      process.addProcessListener(object : ProcessListener {
        override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
          if (outputType != ProcessOutputTypes.STDOUT) return
          LogcatParser.parse(event.text)?.let { line -> ui { add(line) } }
        }
      })
      ui {
        filter = filter.copy(pid = pid)
        status.text = AndroidBundle.message("status.logcat.running", serial)
        handler = process
        process.startNotify()
      }
    }
  }

  private fun stop() {
    handler?.destroyProcess()
    handler = null
    status.text = ""
  }

  private fun add(line: LogcatLine) {
    lines.addLast(line)
    if (lines.size > MAX_LINES) lines.removeFirst()
    if (filter.accepts(line)) output.append("$line\n")
  }

  private fun refilter() {
    filter = filter.copy(minLevel = (levelBox.selectedItem as String)[0], text = textField.text.trim())
    output.text = lines.filter(filter::accepts).joinToString("") { "$it\n" }
  }

  private fun ui(block: () -> Unit) = ApplicationManager.getApplication().invokeLater(block, ModalityState.any(), project.disposed)

  override fun dispose() = stop()

  companion object {
    private const val MAX_LINES = 5000
    private const val BACKLOG = "500"
    private const val PACKAGE_COLUMNS = 18
    private const val TEXT_COLUMNS = 14
  }
}
