chrome.runtime.onMessage.addListener((zoom, sender) => {
    if (sender.tab && [0.8, 1, 1.25, 2].includes(zoom)) {
        chrome.tabs.setZoom(sender.tab.id, zoom);
    }
});
