document.addEventListener("DOMContentLoaded", async () => {
  const status = document.getElementById("dashboardStatus");
  const ids = ["totalMenu","activeMenu","soldOutMenu","totalCategories","totalEvents","totalFacilities","totalAdmins"];
  const format = (value) => Number(value || 0).toLocaleString("id-ID");

  try {
    const response = await fetch("/api/admin/dashboard/summary", {
      credentials: "same-origin",
      cache: "no-store"
    });
    if (response.status === 401 || response.status === 403) {
      window.location.replace("/admin/login.html");
      return;
    }
    if (!response.ok) throw new Error(`Gagal memuat ringkasan (HTTP ${response.status}).`);
    const data = await response.json();
    ids.forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.textContent = format(data[id]);
    });
    status.textContent = "Data ringkasan berhasil diperbarui dari database.";
  } catch (error) {
    status.textContent = error.message || "Ringkasan belum dapat dimuat.";
    status.style.color = "#A33C32";
    console.error("Dashboard Admin:", error);
  }
});
