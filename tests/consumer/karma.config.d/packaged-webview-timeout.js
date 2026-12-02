// SPDX-License-Identifier: Apache-2.0
// Keep the outer deadline above the coroutine test's 45-second deadline.
config.client.mocha = { ...config.client.mocha, timeout: 60000 };
// Allow Mocha to report a timeout before Karma disconnects a quiet browser.
config.browserNoActivityTimeout = 75000;
