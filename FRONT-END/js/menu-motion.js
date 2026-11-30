(() => {
  if (document.body.dataset.page !== "menu") return;

  const header = document.getElementById("site-header");
  const divider = document.getElementById("menu-divider");
  const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
  let frame = null;

  function syncBarHeight() {
    const height = header?.getBoundingClientRect().height || 0;
    const fallback = parseFloat(
      getComputedStyle(document.body).getPropertyValue("--nav-h")
    ) || 72;

    document.body.style.setProperty("--bar-h", `${(height || fallback) + 12}px`);
  }

  function updatePhoto() {
    frame = null;
    if (reducedMotion.matches) return;

    const { top } = divider.getBoundingClientRect();
    divider.style.setProperty("--divider-photo-y", `${-top}px`);
  }

  function schedulePhoto() {
    if (divider && frame === null) {
      frame = requestAnimationFrame(updatePhoto);
    }
  }

  function syncLayout() {
    syncBarHeight();
    divider?.style.setProperty("--divider-viewport-h", `${window.innerHeight}px`);
    schedulePhoto();
  }

  addEventListener("scroll", schedulePhoto, { passive: true });
  addEventListener("resize", syncLayout);
  addEventListener("load", syncLayout, { once: true });
  reducedMotion.addEventListener("change", schedulePhoto);

  if ("ResizeObserver" in window) {
    const observer = new ResizeObserver(syncLayout);
    if (header) observer.observe(header);
    if (divider) observer.observe(divider);
  }

  syncLayout();
})();