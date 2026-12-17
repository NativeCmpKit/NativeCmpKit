// SPDX-License-Identifier: Apache-2.0
// The executable copies Compose resources beside its generated Kotlin scripts.
config.files.push({
    pattern: "kotlin/composeResources/**/*.ttf",
    included: false,
    served: true,
    watched: false,
});
config.proxies["/composeResources/"] = "/base/kotlin/composeResources/";
// Font preload waits for a browser fetch and the next Compose frame.
config.client.mocha = { ...config.client.mocha, timeout: 20000 };
