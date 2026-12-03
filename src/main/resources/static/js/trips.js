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

const tripMapElement = document.querySelector("#trip-map");
const tripMapStatus = tripMapElement?.querySelector("[data-map-status]");
const placeDialog = document.querySelector("#trip-place-dialog");
let pendingReviews;
let tripMapLoadTimer;

function openPlaceDetails(item) {
    if (!placeDialog || placeDialog.open) return;
    placeDialog.querySelector("[data-dialog-title]").textContent = item.dataset.mapTitle;
    placeDialog.querySelector("[data-dialog-address]").textContent =
        item.querySelector("[data-place-address]").textContent.trim();
    placeDialog.querySelector("[data-dialog-facts]").textContent =
        item.querySelector("[data-place-facts]").textContent.trim();
    placeDialog.showModal();
    loadPlaceReviews(item.querySelector("[data-review-url]").dataset.reviewUrl);
}

async function loadPlaceReviews(url) {
    pendingReviews?.abort();
    const controller = new AbortController();
    pendingReviews = controller;
    const status = placeDialog.querySelector("[data-review-status]");
    const results = placeDialog.querySelector("[data-review-results]");
    results.replaceChildren();
    status.textContent = "블로그 글을 불러오고 있어요.";
    try {
        const response = await fetch(url, {signal: controller.signal, headers: {Accept: "application/json"}});
        if (!response.headers.get("content-type")?.includes("application/json")) throw new Error();
        const data = await response.json();
        if (controller.signal.aborted || !placeDialog.open) return;
        if (!response.ok) {
            status.textContent = data.message || "블로그 글을 불러오지 못했어요.";
            return;
        }
        data.forEach((post) => {
            if (!/^https?:\/\//i.test(post.link)) return;
            const entry = document.createElement("li");
            const link = document.createElement("a");
            link.href = post.link;
            link.target = "_blank";
            link.rel = "noopener noreferrer";
            link.textContent = post.title;
            entry.append(link);
            if (post.blogger) {
                const blogger = document.createElement("small");
                blogger.textContent = post.blogger;
                entry.append(blogger);
            }
            if (post.description) {
                const description = document.createElement("p");
                description.textContent = post.description;
                entry.append(description);
            }
            results.append(entry);
        });
        status.textContent = results.childElementCount ? "" : "검색된 블로그 글이 없어요.";
    } catch (error) {
        if (!controller.signal.aborted && placeDialog.open) {
            status.textContent = "블로그 글을 불러오지 못했어요. 팝업을 다시 열어 시도해 주세요.";
        }
    }
}

placeDialog?.addEventListener("close", () => {
    if (!placeDialog.open) pendingReviews?.abort();
});

document.querySelectorAll("[data-place-trigger]").forEach((button) => {
    button.addEventListener("click", () => openPlaceDetails(button.closest("li")));
});

const showTripMapError = () => {
    if (!tripMapElement || !tripMapStatus || tripMapElement.getAttribute("aria-busy") !== "true") return;
    tripMapStatus.textContent = "지도를 불러오지 못했어요. Maps Client ID와 허용 URL(http://localhost)을 확인해 주세요.";
    tripMapElement.setAttribute("aria-busy", "false");
};

window.mapApiLoadFailed = showTripMapError;
window.initTripMap = () => {
    if (!tripMapElement) return;
    if (!window.naver?.maps) {
        showTripMapError();
        return;
    }

    const lat = Number(tripMapElement.dataset.lat);
    const lng = Number(tripMapElement.dataset.lng);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
        showTripMapError();
        return;
    }

    try {
        const map = new window.naver.maps.Map(tripMapElement, {
            center: new window.naver.maps.LatLng(lat, lng),
            zoom: 12,
            zoomControl: true,
            zoomControlOptions: { position: window.naver.maps.Position.TOP_RIGHT },
            mapDataControl: false
        });
        const stops = [...document.querySelectorAll(".trip-timeline > li[data-map-lat][data-map-lng]")]
            .map((item) => ({
                lat: item.dataset.mapLat.trim() ? Number(item.dataset.mapLat) : Number.NaN,
                lng: item.dataset.mapLng.trim() ? Number(item.dataset.mapLng) : Number.NaN,
                title: item.dataset.mapTitle || "여행 장소",
                item
            }))
            .filter((stop) => Number.isFinite(stop.lat) && Number.isFinite(stop.lng));
        const positions = stops.map((stop) => new window.naver.maps.LatLng(stop.lat, stop.lng));

        if (positions.length > 1) {
            new window.naver.maps.Polyline({
                map,
                path: positions,
                strokeColor: "#287a73",
                strokeOpacity: 0.9,
                strokeWeight: 4,
                strokeLineCap: "round",
                strokeLineJoin: "round",
                clickable: false
            });
            map.fitBounds(positions, { top: 48, right: 48, bottom: 48, left: 48, maxZoom: 15 });
        } else if (positions.length === 1) {
            map.setCenter(positions[0]);
            map.setZoom(14);
        }

        stops.forEach((stop, index) => {
            const marker = document.createElement("span");
            marker.className = "trip-map-marker";
            marker.setAttribute("aria-hidden", "true");
            marker.textContent = String(index + 1);
            const mapMarker = new window.naver.maps.Marker({
                map,
                position: positions[index],
                title: `${index + 1}. ${stop.title}`,
                icon: {
                    content: marker,
                    size: new window.naver.maps.Size(36, 36),
                    anchor: new window.naver.maps.Point(18, 18)
                }
            });
            window.naver.maps.Event.addListener(mapMarker, "click", () => openPlaceDetails(stop.item));
        });
        window.clearTimeout(tripMapLoadTimer);
        tripMapElement.setAttribute("aria-busy", "false");
        tripMapStatus?.remove();
    } catch (error) {
        console.error("Unable to initialize NAVER map", error);
        showTripMapError();
    }
};

if (tripMapElement) tripMapLoadTimer = window.setTimeout(showTripMapError, 12000);

document.querySelectorAll('[data-sortable-list="true"]').forEach((list) => {
    const form = list.parentElement.querySelector("[data-reorder-form]");
    const status = list.parentElement.querySelector("[data-reorder-status]");
    if (!form) return;

    let draggedItem = null;
    const items = () => [...list.querySelectorAll(":scope > li[data-sort-order]")];
    const updateButtons = () => {
        const current = items();
        current.forEach((item, index) => {
            const up = item.querySelector('[data-move-stop="up"]');
            const down = item.querySelector('[data-move-stop="down"]');
            if (up) up.disabled = index === 0;
            if (down) down.disabled = index === current.length - 1;
        });
    };
    const saveOrder = () => {
        form.querySelectorAll('input[name="sortOrders"]').forEach((input) => input.remove());
        items().forEach((item) => {
            const input = document.createElement("input");
            input.type = "hidden";
            input.name = "sortOrders";
            input.value = item.dataset.sortOrder;
            form.append(input);
        });
        if (status) status.textContent = "새 일정 순서를 저장하고 있어요.";
        form.requestSubmit();
    };

    list.addEventListener("dragstart", (event) => {
        const item = event.target.closest("li[data-sort-order]");
        if (!item) return;
        draggedItem = item;
        item.classList.add("is-dragging");
        event.dataTransfer.effectAllowed = "move";
        event.dataTransfer.setData("text/plain", item.dataset.sortOrder);
    });
    list.addEventListener("dragover", (event) => {
        if (!draggedItem) return;
        const target = event.target.closest("li[data-sort-order]");
        if (!target || target === draggedItem) return;
        event.preventDefault();
        const bounds = target.getBoundingClientRect();
        const insertAfter = event.clientY > bounds.top + bounds.height / 2;
        list.insertBefore(draggedItem, insertAfter ? target.nextSibling : target);
    });
    list.addEventListener("drop", (event) => {
        if (!draggedItem) return;
        event.preventDefault();
        saveOrder();
    });
    list.addEventListener("dragend", () => {
        if (draggedItem) draggedItem.classList.remove("is-dragging");
        draggedItem = null;
        updateButtons();
    });
    list.addEventListener("click", (event) => {
        const button = event.target.closest("[data-move-stop]");
        if (!button || button.disabled) return;
        const item = button.closest("li[data-sort-order]");
        if (button.dataset.moveStop === "up") list.insertBefore(item, item.previousElementSibling);
        else list.insertBefore(item.nextElementSibling, item);
        updateButtons();
        saveOrder();
    });
    updateButtons();
});

const budgetPie = document.querySelector("[data-budget-pie]");
if (budgetPie) {
    const rows = [...budgetPie.parentElement.querySelectorAll("[data-budget-value]")];
    const colors = ["#216a62", "#b06135", "#5066a0", "#94607c", "#638044", "#267f97"];
    const total = rows.reduce((sum, row) => sum + Number(row.dataset.budgetValue), 0);
    let amount = 0;
    const segments = rows.map((row) => {
        const color = colors[Number(row.dataset.chartIndex)];
        row.style.setProperty("--chart-color", color);
        const start = amount / total;
        amount += Number(row.dataset.budgetValue);
        return `${color} ${start}turn ${amount / total}turn`;
    });
    budgetPie.style.backgroundImage = `conic-gradient(${segments.join(", ")})`;
    budgetPie.hidden = false;
}

const preferenceRadar = document.querySelector("[data-preference-radar]");
if (preferenceRadar) {
    const rows = [...preferenceRadar.parentElement.querySelectorAll("[data-preference-count]")];
    const total = rows.reduce((sum, row) => sum + Number(row.dataset.preferenceCount), 0);
    const point = (index, scale) => {
        const angle = index * 2 * Math.PI / rows.length - Math.PI / 2;
        return [160 + 94 * scale * Math.cos(angle), 130 + 94 * scale * Math.sin(angle)];
    };
    const addShape = (name, attrs) => {
        const shape = document.createElementNS("http://www.w3.org/2000/svg", name);
        Object.entries(attrs).forEach(([attribute, value]) => shape.setAttribute(attribute, value));
        preferenceRadar.append(shape);
        return shape;
    };
    [0.25, 0.5, 0.75, 1].forEach((scale) => {
        addShape("polygon", {
            "class": "trip-radar-grid",
            points: rows.map((_, index) => point(index, scale).join(",")).join(" ")
        });
    });
    rows.forEach((row, index) => {
        const [x2, y2] = point(index, 1);
        addShape("line", {"class": "trip-radar-grid", x1: 160, y1: 130, x2, y2});
        const [x, y] = point(index, 1.24);
        addShape("text", {x, y, "text-anchor": "middle", "dominant-baseline": "middle"})
            .textContent = row.querySelector("span").textContent.trim();
    });
    const values = rows.map((row, index) => point(index, Number(row.dataset.preferenceCount) / total));
    addShape("polygon", {"class": "trip-radar-values", points: values.map((value) => value.join(",")).join(" ")});
    values.forEach(([cx, cy]) => addShape("circle", {"class": "trip-radar-dot", cx, cy, r: 3}));
}

