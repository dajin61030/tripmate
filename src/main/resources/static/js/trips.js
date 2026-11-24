document.querySelectorAll("[data-loading-form]").forEach((form) => {
    const button = form.querySelector("button[type=submit]");
    const status = form.querySelector("[data-loading-status]");
    form.addEventListener("submit", (event) => {
        if (button.disabled) {
            event.preventDefault();
            return;
        }
        button.disabled = true;
        status.hidden = false;
    });
    window.addEventListener("pageshow", () => {
        button.disabled = false;
        status.hidden = true;
    });
});

