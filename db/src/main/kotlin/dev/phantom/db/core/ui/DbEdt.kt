// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
package dev.phantom.db.core.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState

/**
 * Runs [block] on the EDT and waits for it, from a background thread that holds no read lock. The modality is the
 * calling thread's: inside a modal task (Test Connection in the data source dialog) the prompt shows over that dialog,
 * elsewhere it waits for open modal dialogs instead of slipping under them as ModalityState.any() allowed.
 */
internal fun <T> invokeAndWaitOnEdt(block: () -> T): T {
  val app = ApplicationManager.getApplication()
  check(!app.isReadAccessAllowed) { "invokeAndWaitOnEdt under a read lock would deadlock with a pending write action" }
  var result: Result<T>? = null
  app.invokeAndWait({ result = runCatching(block) }, ModalityState.defaultModalityState())
  return result!!.getOrThrow()
}
