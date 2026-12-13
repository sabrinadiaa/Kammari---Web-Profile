(() => {
  "use strict";

  const path = window.location.pathname;
  const isPublicAdminPage = /\/admin\/(login|forgot-password|reset-password)\.html$/.test(path);
  if (isPublicAdminPage) return;

  const loginUrl = "/admin/login.html";
  const sidebar = document.querySelector(".sidebar");
  if (!sidebar) return;

  const icon = {
    dashboard: '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/>',
    menu: '<path d="M4 6h16M4 12h16M4 18h16"/>',
    tags: '<path d="M20 13 13 20 3 10V4h6l11 9Z"/><circle cx="7.5" cy="7.5" r="1"/>',
    event: '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M7 3v4M17 3v4M3 10h18"/>',
    facility: '<path d="M3 21V7l9-4 9 4v14"/><path d="M9 21v-7h6v7"/>',
    users: '<path d="M16 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="10" cy="7" r="4"/><path d="M20 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"/>',
    profile: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
    logout: '<path d="M10 17l5-5-5-5M15 12H3"/><path d="M12 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-6"/>',
    external: '<path d="M14 3h7v7M10 14 21 3"/><path d="M19 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2h6"/>'
  };
  const svg = (name) => `<svg viewBox="0 0 24 24" aria-hidden="true">${icon[name] || icon.dashboard}</svg>`;

  const nav = sidebar.querySelector(".sidebar-nav");
  if (nav) {
    const items = [
      ["dashboard", "Dashboard", "/admin/dashboard.html", "dashboard.html"],
      ["menu", "Kelola Menu", "/admin/menu.html", "menu.html"],
      ["tags", "Kelola Kategori", "/admin/categories.html", "categories.html"],
      ["event", "Kelola Event", "/admin/event.html", "event.html"],
      ["facility", "Kelola Fasilitas", "/admin/facility.html", "facility.html"],
      ["users", "Manajemen Akun Admin", "/admin/accounts.html", "accounts.html"],
      ["profile", "Profil", "/admin/profile.html", "profile.html"]
    ];
    const current = path.split("/").pop();
    nav.innerHTML = items.map(([ico, label, href, file]) =>
      `<a class="nav-link${current === file ? " active" : ""}" href="${href}" ${current === file ? 'aria-current="page"' : ""}>${svg(ico)}<span>${label}</span></a>`
    ).join("");
  }

  const brand = sidebar.querySelector(".sidebar-brand, .ku-brand-link");
  if (brand) brand.setAttribute("href", "/admin/dashboard.html");

  const bottom = sidebar.querySelector(".sidebar-bottom");
  if (bottom) {
    bottom.innerHTML = `
      <div class="sidebar-branch"><span class="branch-dot"></span><span>Gresik &amp; Surabaya</span></div>
      <a class="admin-website-link" href="/" target="_blank" rel="noopener">${svg("external")}<span>Lihat Website</span></a>
      <button type="button" class="logout-button" id="adminLogoutButton">${svg("logout")}<span>Keluar</span></button>
      <small>© 2026 Kammari</small>`;
  }

  const title = document.querySelector(".topbar-title");
  if (title && !title.textContent.trim()) title.textContent = "Kammari Management";

  let sidebarToggle = document.getElementById("sidebarToggle");
  if (!sidebarToggle) {
    const topbar = document.querySelector(".topbar");
    if (topbar) {
      sidebarToggle = document.createElement("button");
      sidebarToggle.type = "button";
      sidebarToggle.id = "sidebarToggle";
      sidebarToggle.className = "admin-mobile-toggle";
      sidebarToggle.setAttribute("aria-label", "Buka navigasi");
      sidebarToggle.setAttribute("aria-expanded", "false");
      sidebarToggle.textContent = "☰";
      topbar.prepend(sidebarToggle);
    }
  }
  if (sidebarToggle) {
    sidebarToggle.addEventListener("click", () => {
      const open = sidebar.classList.toggle("open");
      sidebarToggle.setAttribute("aria-expanded", String(open));
    });
  }
  nav?.addEventListener("click", (event) => {
    if (event.target.closest("a")) {
      sidebar.classList.remove("open");
      sidebarToggle?.setAttribute("aria-expanded", "false");
    }
  });
  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") {
      sidebar.classList.remove("open");
      sidebarToggle?.setAttribute("aria-expanded", "false");
    }
  });

  document.addEventListener("click", async (event) => {
    const button = event.target.closest("#adminLogoutButton");
    if (!button) return;
    button.disabled = true;
    try {
      const csrfResponse = await fetch("/api/auth/csrf", {
        credentials: "same-origin",
        cache: "no-store"
      });
      if (!csrfResponse.ok) throw new Error("Tidak dapat mengambil token keamanan.");
      const csrf = await csrfResponse.json();
      const response = await fetch("/api/auth/logout", {
        method: "POST",
        credentials: "same-origin",
        headers: { [csrf.headerName]: csrf.token }
      });
      if (!response.ok && response.status !== 204) throw new Error("Logout gagal.");
      window.location.replace(loginUrl);
    } catch (error) {
      button.disabled = false;
      alert(error.message || "Logout gagal.");
    }
  });

  fetch("/api/admin/me", { credentials: "same-origin", cache: "no-store" })
    .then((response) => {
      if (response.status === 401 || response.status === 403) {
        window.location.replace(loginUrl);
        return null;
      }
      if (!response.ok) throw new Error("Gagal memverifikasi sesi Admin.");
      return response.json();
    })
    .then((admin) => {
      if (!admin) return;
      const chip = document.querySelector(".owner-indicator");
      if (chip) chip.textContent = admin.isPrimaryAdmin ? "Admin Utama" : "Admin";
      if (!admin.isPrimaryAdmin) {
        const accountLink = nav?.querySelector('a[href="/admin/accounts.html"]');
        if (accountLink) accountLink.hidden = true;
      }
      document.querySelectorAll("[data-admin-name]").forEach((el) => {
        el.textContent = admin.fullName || admin.username;
      });
    })
    .catch((error) => console.error("Verifikasi Admin:", error));
})();
