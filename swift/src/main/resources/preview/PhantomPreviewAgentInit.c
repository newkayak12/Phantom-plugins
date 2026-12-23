// Copyright 2026 Phantom contributors. Use of this source code is governed by the Apache 2.0 license.
// Starts the preview agent when dyld loads it into the host app, before the app's main runs.
extern void phantom_preview_agent_start(void);

__attribute__((constructor)) static void phantom_preview_agent_init(void) {
  phantom_preview_agent_start();
}
