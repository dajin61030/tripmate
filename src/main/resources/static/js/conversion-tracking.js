(() => {
    const allowed = new Set(['sign_up', 'login', 'trip_created', 'trip_invite_created', 'trip_invite_accepted', 'expense_created', 'settlement_completed']);
    const url = new URL(window.location.href);
    const fromQuery = url.searchParams.get('track');
    const eventName = document.body.dataset.conversionEvent || fromQuery;
    const measurementId = document.body.dataset.ga4MeasurementId;
    if (!measurementId || !/^G-[A-Z0-9]+$/.test(measurementId)) return;

    if (fromQuery) {
        url.searchParams.delete('track');
        window.history.replaceState({}, document.title, `${url.pathname}${url.search}${url.hash}`);
    }
    window.dataLayer = window.dataLayer || [];
    window.gtag = window.gtag || function () { window.dataLayer.push(arguments); };
    const tag = document.createElement('script');
    tag.async = true;
    tag.src = `https://www.googletagmanager.com/gtag/js?id=${encodeURIComponent(measurementId)}`;
    document.head.appendChild(tag);
    window.gtag('js', new Date());
    const config = document.body.dataset.ga4Debug === 'true' ? { debug_mode: true } : {};
    window.gtag('config', measurementId, config);
    if (allowed.has(eventName)) window.gtag('event', eventName);
})();
