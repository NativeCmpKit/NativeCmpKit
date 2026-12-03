const root = document.documentElement;
const request = "data-nativecmpkit-page-zoom";
new MutationObserver(() => {
    chrome.runtime.sendMessage(Number(root.getAttribute(request)));
}).observe(root, { attributeFilter: [request] });
root.setAttribute("data-nativecmpkit-page-zoom-driver", "");
