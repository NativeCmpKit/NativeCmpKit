// SPDX-License-Identifier: Apache-2.0
// Keep the outer deadline above the coroutine test's 45-second deadline.
config.client.mocha = { ...config.client.mocha, timeout: 60000 };
// Allow Mocha to report a timeout before Karma disconnects a quiet browser.
config.browserNoActivityTimeout = 75000;

// Skiko needs a WebGL context even on hosted runners without a hardware GPU.
config.customLaunchers = {
  ...config.customLaunchers,
  PackagedWebViewChrome: {
    base: 'ChromeHeadless',
    flags: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader']
  }
};
config.browsers = config.browsers.map(browser =>
  browser === 'ChromeHeadless' ? 'PackagedWebViewChrome' : browser
);
