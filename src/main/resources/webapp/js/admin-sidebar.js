(function () {
  var STORAGE_KEY = "ticketchess.adminSidebarCollapsed";
  var MQ = window.matchMedia("(min-width: 768px)");
  var sidebar = document.getElementById("adminSidebar");
  var backdrop = document.getElementById("adminSidebarBackdrop");
  var toggle = document.getElementById("adminSidebarToggle");
  var openBtn = document.getElementById("adminSidebarOpen");
  if (!sidebar || !toggle) {
    return;
  }

  var collapseLabel = toggle.getAttribute("title") || "Collapse";
  var expandLabel = toggle.getAttribute("data-expand-label") || "Expand";

  function isDesktop() {
    return MQ.matches;
  }

  function setCollapsed(collapsed) {
    sidebar.classList.toggle("is-collapsed", collapsed);
    toggle.setAttribute("aria-expanded", collapsed ? "false" : "true");
    toggle.setAttribute("title", collapsed ? expandLabel : collapseLabel);
    var icon = toggle.querySelector("i");
    if (icon) {
      icon.className = collapsed ? "bi bi-chevron-double-right" : "bi bi-chevron-double-left";
    }
    try {
      localStorage.setItem(STORAGE_KEY, collapsed ? "1" : "0");
    } catch (e) {
      /* ignore */
    }
  }

  function setMobileOpen(open) {
    sidebar.classList.toggle("is-mobile-open", open);
    if (backdrop) {
      backdrop.hidden = !open;
    }
    if (openBtn) {
      openBtn.setAttribute("aria-expanded", open ? "true" : "false");
    }
    document.body.classList.toggle("admin-sidebar-mobile-open", open);
  }

  function applyForViewport() {
    if (isDesktop()) {
      setMobileOpen(false);
      var stored = "0";
      try {
        stored = localStorage.getItem(STORAGE_KEY) || "0";
      } catch (e) {
        stored = "0";
      }
      setCollapsed(stored === "1");
    } else {
      sidebar.classList.remove("is-collapsed");
      setMobileOpen(false);
    }
  }

  toggle.addEventListener("click", function () {
    if (isDesktop()) {
      setCollapsed(!sidebar.classList.contains("is-collapsed"));
    } else {
      setMobileOpen(false);
    }
  });

  if (openBtn) {
    openBtn.addEventListener("click", function () {
      setMobileOpen(true);
    });
  }

  if (backdrop) {
    backdrop.addEventListener("click", function () {
      setMobileOpen(false);
    });
  }

  document.addEventListener("keydown", function (event) {
    if (event.key === "Escape" && sidebar.classList.contains("is-mobile-open")) {
      setMobileOpen(false);
    }
  });

  if (typeof MQ.addEventListener === "function") {
    MQ.addEventListener("change", applyForViewport);
  } else if (typeof MQ.addListener === "function") {
    MQ.addListener(applyForViewport);
  }

  applyForViewport();
})();
