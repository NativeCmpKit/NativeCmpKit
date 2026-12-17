const root = document.documentElement;
const request = "data-nativra-page-zoom";
new MutationObserver(() => {
    chrome.runtime.sendMessage(Number(root.getAttribute(request)));
}).observe(root, { attributeFilter: [request] });
root.setAttribute("data-nativra-page-zoom-driver", "");
