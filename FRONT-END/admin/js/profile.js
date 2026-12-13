document.addEventListener("DOMContentLoaded", async () => {
  const status = document.getElementById("profileStatus");
  try {
    const response = await fetch("/api/admin/me", { credentials:"same-origin", cache:"no-store" });
    if (response.status === 401 || response.status === 403) {
      location.replace("/admin/login.html");
      return;
    }
    if (!response.ok) throw new Error(`Gagal mengambil profil (HTTP ${response.status}).`);
    const admin = await response.json();
    document.getElementById("profileName").value = admin.fullName || "";
    document.getElementById("profileUsername").value = admin.username || "";
    document.getElementById("profileEmail").value = admin.email || "";
    document.getElementById("profileRole").value = admin.isPrimaryAdmin ? "Admin Utama" : "Admin";
    status.textContent = "Informasi akun berhasil dimuat.";
  } catch (error) {
    status.textContent = error.message;
    status.style.color = "#A33C32";
  }
});
