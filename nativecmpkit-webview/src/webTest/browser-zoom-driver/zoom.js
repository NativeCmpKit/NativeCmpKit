chrome.runtime.onMessage.addListener((zoom, sender) => {
    if (!sender.tab || typeof sender.tab.url !== "string" || ![0.8, 1, 1.25, 2].includes(zoom)) {
        return;
    }
    let tabUrl;
    try {
        tabUrl = new URL(sender.tab.url);
    } catch {
        return;
    }
    if (tabUrl.protocol === "http:" && ["localhost", "127.0.0.1"].includes(tabUrl.hostname)) {
        chrome.tabs.setZoom(sender.tab.id, zoom);
    }
});
