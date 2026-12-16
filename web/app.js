(() => {
  const state = {
    token: sessionStorage.getItem("sitesphere_token") || "",
    user: null,
    staffSort: "recommended",
    staffDept: "",
    notifUnreadOnly: false,
    adminComplaints: [],
    vacantRoomsCount: 0
  };

  // ==================================================
  // UTILITIES
  // ==================================================

  const EMAIL_REGEX = /^[A-Za-z]+[0-9]+@gmail\.com$/;
  const EMAIL_RULE_MSG = "Invalid email! Format must be text followed by numbers and @gmail.com (e.g. hitesh29@gmail.com).";

  function isValidEmail(email) {
    return EMAIL_REGEX.test(String(email || "").trim());
  }

  function esc(val) {
    if (val === null || val === undefined) return "";
    return String(val)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function showToast(message, type = "info") {
    const container = document.getElementById("toast-container");
    const el = document.createElement("div");
    el.className = `toast ${type === "success" ? "toast-success" : type === "error" ? "toast-error" : ""}`;
    el.textContent = message;
    container.appendChild(el);
    setTimeout(() => el.remove(), 3800);
  }

  async function api(url, options = {}) {
    const headers = { "Content-Type": "application/json", ...(options.headers || {}) };
    if (state.token) {
      headers["X-Session-Token"] = state.token;
    }
    const res = await fetch(url, { ...options, headers });
    let data = {};
    try {
      data = await res.json();
    } catch {
      data = { ok: false, message: "Invalid server response." };
    }
    if (res.status === 401 && state.token) {
      clearSession();
    }
    if (!res.ok || data.ok === false) {
      throw new Error(data.message || `Request failed (${res.status})`);
    }
    return data;
  }

  function priorityBadge(p) {
    const val = (p || "Medium").toLowerCase();
    const cls = val === "critical" || val === "emergency" ? "badge-critical"
      : val === "high" ? "badge-high"
      : val === "low" ? "badge-low" : "badge-medium";
    return `<span class="badge ${cls}">${esc(p || "Medium")}</span>`;
  }

  function statusBadge(s) {
    const val = (s || "Pending").toLowerCase();
    const cls = val === "resolved" || val === "completed" ? "badge-resolved"
      : val === "in progress" ? "badge-progress"
      : val === "assigned" ? "badge-assigned" : "badge-pending";
    return `<span class="badge ${cls}">${esc(s || "Pending")}</span>`;
  }

  function availabilityBadge(a) {
    const isAvail = (a || "").toLowerCase() === "available";
    return `<span class="badge ${isAvail ? "badge-available" : "badge-busy"}">${esc(a || "Unknown")}</span>`;
  }

  function setBusy(btn, busy, label) {
    if (!btn) return;
    if (busy) {
      btn.dataset.origText = btn.textContent;
      btn.disabled = true;
      if (label) btn.textContent = label;
    } else {
      btn.disabled = false;
      if (btn.dataset.origText) btn.textContent = btn.dataset.origText;
    }
  }

  // ==================================================
  // AUTHENTICATION & STARTUP
  // ==================================================

  async function loadPremisesDropdown(preselectId = null) {
    const select = document.getElementById("login-premises-select");
    const idInput = document.getElementById("login-premises-id");
    try {
      const data = await api("/api/premises");
      const list = data.premises || [];
      if (list.length === 0) {
        select.innerHTML = `<option value="">No premises registered yet (use Register Premises)</option>`;
        return;
      }
      select.innerHTML = `<option value="">-- Choose a premises --</option>` + list.map(p =>
        `<option value="${p.premisesId}">#${p.premisesId} — ${esc(p.name)} (${esc(p.category)})</option>`
      ).join("");

      const targetId = preselectId || (list.length === 1 ? String(list[0].premisesId) : "");
      if (targetId) {
        select.value = String(targetId);
        idInput.value = String(targetId);
      }
    } catch {
      select.innerHTML = `<option value="">Enter Premises ID manually below</option>`;
    }
  }

  function clearSession() {
    state.token = "";
    state.user = null;
    sessionStorage.removeItem("sitesphere_token");
    document.getElementById("app-view").classList.add("hidden");
    document.getElementById("auth-view").classList.remove("hidden");
    loadPremisesDropdown();
  }

  async function enterApp(user) {
    state.user = user;
    document.getElementById("auth-view").classList.add("hidden");
    document.getElementById("app-view").classList.remove("hidden");

    document.getElementById("nav-premises").textContent = `${user.premisesName} (#${user.premisesId})`;
    document.getElementById("nav-role").textContent = user.role;
    document.getElementById("nav-username").textContent = user.name;
    updateUnreadBadge(user.unreadNotifications || 0);

    document.getElementById("admin-dashboard").classList.add("hidden");
    document.getElementById("occupant-dashboard").classList.add("hidden");
    document.getElementById("staff-dashboard").classList.add("hidden");

    const role = (user.role || "").toLowerCase();
    if (role === "admin") {
      document.getElementById("admin-dashboard").classList.remove("hidden");
      await refreshAdminAll();
    } else if (role === "occupant") {
      document.getElementById("occupant-dashboard").classList.remove("hidden");
      await refreshOccupantAll();
    } else if (role === "staff") {
      document.getElementById("staff-dashboard").classList.remove("hidden");
      await refreshStaffAll();
    }
  }

  function updateUnreadBadge(count) {
    const badge = document.getElementById("nav-unread-badge");
    if (count > 0) {
      badge.textContent = count;
      badge.classList.remove("hidden");
    } else {
      badge.classList.add("hidden");
    }
  }

  // ==================================================
  // ADMIN VIEW
  // ==================================================

  async function refreshAdminAll() {
    await Promise.all([
      loadAdminOverview(),
      loadAdminComplaints(),
      loadAdminStaff(),
      loadAdminRooms(),
      loadNotifications("admin-notifications-list")
    ]);
  }

  async function loadAdminOverview() {
    const data = await api("/api/admin/overview");
    const a = data.analytics;

    const kpis = [
      { label: "Total Complaints", value: a.totalComplaints },
      { label: "Pending", value: a.pendingCount },
      { label: "Assigned", value: a.assignedCount },
      { label: "In Progress", value: a.inProgressCount },
      { label: "Resolved", value: a.completedCount },
      { label: "Available Staff", value: a.availableStaffCount },
      { label: "Busy Staff", value: a.busyStaffCount },
      { label: "Avg Rating", value: a.avgStaffRating !== null ? `${a.avgStaffRating} / 5` : "N/A" }
    ];

    document.getElementById("admin-kpi-grid").innerHTML = kpis.map(k => `
      <div class="kpi-card">
        <div class="kpi-label">${esc(k.label)}</div>
        <div class="kpi-value">${esc(k.value)}</div>
      </div>
    `).join("");

    const total = a.totalComplaints || 0;
    const statusItems = [
      { label: "Pending", count: a.statusDist?.Pending || 0, color: "#d97706" },
      { label: "Assigned", count: a.statusDist?.Assigned || 0, color: "#2563eb" },
      { label: "In Progress", count: a.statusDist?.["In Progress"] || 0, color: "#0284c7" },
      { label: "Resolved", count: a.completedCount || 0, color: "#16a34a" }
    ];
    document.getElementById("admin-status-bars").innerHTML = renderBars(statusItems, total);

    const priorityItems = [
      { label: "Critical", count: a.priorityDist?.Critical || 0, color: "#dc2626" },
      { label: "High", count: a.priorityDist?.High || 0, color: "#a21caf" },
      { label: "Medium", count: a.priorityDist?.Medium || 0, color: "#d97706" },
      { label: "Low", count: a.priorityDist?.Low || 0, color: "#16a34a" }
    ];
    document.getElementById("admin-priority-bars").innerHTML = renderBars(priorityItems, total);

    document.getElementById("admin-summary-facts").innerHTML = [
      { k: "Unresolved Complaints", v: a.unresolvedCount },
      { k: "Critical Complaints", v: a.criticalCount },
      { k: "High-Rated Staff (>= 4.0)", v: a.highRatedStaffCount },
      { k: "Most Common Category", v: a.topCategoryName ? `${a.topCategoryName} (${a.topCategoryCount})` : "N/A" },
      { k: "Avg Resolution Time", v: a.avgResolutionHours !== null ? `${a.avgResolutionHours} hrs` : "N/A" }
    ].map(item => `
      <div class="kv-item">
        <div class="kv-key">${esc(item.k)}</div>
        <div class="kv-val">${esc(item.v)}</div>
      </div>
    `).join("");

    // Escalation rules & critical list
    const rules = data.escalationRules?.thresholds || {};
    document.getElementById("esc-config-source").textContent = `Source: ${data.escalationRules?.source || "Default"}`;
    document.getElementById("esc-rules-list").innerHTML = ["Critical", "High", "Medium", "Low"].map(level => `
      <div class="kv-item">
        <div class="kv-key">${priorityBadge(level)}</div>
        <div class="kv-val">${esc(rules[level] ?? "-")} hour(s) unresolved</div>
      </div>
    `).join("");

    const critList = data.unresolvedCritical || [];
    const critBox = document.getElementById("esc-critical-list");
    critBox.innerHTML = critList.length === 0
      ? `<p class="muted">No unresolved critical complaints at this time.</p>`
      : critList.map(c => `
        <div class="simple-list-item">
          <div><strong>#${c.complaintId}</strong> — Room ${esc(c.roomNumber)} (${esc(c.category)}) ${statusBadge(c.status)}</div>
          <div class="desc-sub">${esc(c.description)}</div>
        </div>
      `).join("");
  }

  function renderBars(items, total) {
    if (!total) return `<p class="muted">No complaints recorded yet.</p>`;
    return items.map(item => {
      const pct = Math.round((item.count / total) * 100);
      return `
        <div>
          <div class="bar-row-head">
            <span>${esc(item.label)}</span>
            <span>${item.count} (${pct}%)</span>
          </div>
          <div class="bar-track">
            <div class="bar-fill" style="width:${pct}%;background:${item.color}"></div>
          </div>
        </div>
      `;
    }).join("");
  }

  async function loadAdminComplaints() {
    const data = await api("/api/admin/complaints");
    state.adminComplaints = data.complaints || [];
    renderAdminComplaints();
  }

  function renderAdminComplaints() {
    const filter = document.getElementById("admin-complaint-filter").value;
    const rows = state.adminComplaints.filter(c => filter === "ALL" || c.status === filter);
    const tbody = document.getElementById("admin-complaints-tbody");

    if (rows.length === 0) {
      tbody.innerHTML = `<tr><td colspan="8" class="muted">No complaints found.</td></tr>`;
      return;
    }

    tbody.innerHTML = rows.map(c => {
      const isPending = (c.status || "").toLowerCase() === "pending";
      const actions = isPending
        ? `<div class="actions-cell">
            <button class="btn btn-xs btn-primary" data-assign="${c.complaintId}" data-mode="direct">Direct</button>
            <button class="btn btn-xs btn-outline" data-assign="${c.complaintId}" data-mode="thread">Thread</button>
            <button class="btn btn-xs btn-outline" data-assign="${c.complaintId}" data-mode="runnable">Runnable</button>
          </div>`
        : `<span class="muted">${c.escalationCount > 0 ? `Escalated x${c.escalationCount}` : "—"}</span>`;

      return `
        <tr>
          <td>#${c.complaintId}</td>
          <td>${esc(c.roomNumber)}</td>
          <td>${esc(c.occupantName)}</td>
          <td>
            <strong>${esc(c.category)}</strong>
            <div class="desc-sub">${esc(c.description)}</div>
            <div class="desc-sub">Created: ${esc(c.createdAt)}</div>
          </td>
          <td>${priorityBadge(c.priority)}</td>
          <td>${statusBadge(c.status)}</td>
          <td>${c.staffName ? esc(c.staffName) : '<span class="muted">Unassigned</span>'}</td>
          <td>${actions}</td>
        </tr>
      `;
    }).join("");
  }

  async function loadAdminStaff() {
    const qs = new URLSearchParams({ sort: state.staffSort });
    if (state.staffDept) qs.set("dept", state.staffDept);
    const data = await api(`/api/admin/staff?${qs.toString()}`);

    document.getElementById("staff-algo-label").textContent = `Algorithm: ${data.algorithm}`;

    const deptSelect = document.getElementById("staff-dept-filter");
    const currentDept = state.staffDept;
    const depts = Object.keys(data.departments || {});
    deptSelect.innerHTML = `<option value="">All Departments</option>` + depts.map(d =>
      `<option value="${esc(d)}">${esc(d)} (${data.departments[d]})</option>`
    ).join("");
    deptSelect.value = currentDept;

    const tbody = document.getElementById("admin-staff-tbody");
    const list = data.staff || [];
    if (list.length === 0) {
      tbody.innerHTML = `<tr><td colspan="8" class="muted">No staff members registered.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(st => `
      <tr>
        <td>#${st.userId}</td>
        <td><strong>${esc(st.name)}</strong></td>
        <td>${esc(st.department)}</td>
        <td>${st.experience} yrs</td>
        <td>${availabilityBadge(st.availability)}</td>
        <td>${st.rating} (${st.totalReviews})</td>
        <td>${st.workload}</td>
        <td>${st.score !== null ? st.score : '<span class="muted">N/A</span>'}</td>
      </tr>
    `).join("");
  }

  async function loadAdminRooms() {
    const data = await api("/api/admin/rooms");
    const rooms = data.rooms || [];

    const vacantRooms = rooms.filter(r => !r.occupantId);
    state.vacantRoomsCount = vacantRooms.length;

    const roomSelect = document.getElementById("occ-room-number");
    const occSubmitBtn = document.getElementById("occ-submit-btn");
    const hint = document.getElementById("occ-room-hint");

    if (roomSelect) {
      if (vacantRooms.length === 0) {
        roomSelect.innerHTML = `<option value="">No vacant rooms registered — add a room first</option>`;
        roomSelect.disabled = true;
      } else {
        roomSelect.innerHTML = `<option value="">-- Select a registered vacant room --</option>` + vacantRooms.map(r =>
          `<option value="${esc(r.roomNumber)}">Room ${esc(r.roomNumber)} — ${esc(r.roomType)} (Single Seat)</option>`
        ).join("");
        roomSelect.disabled = false;
      }
    }
    if (occSubmitBtn) {
      occSubmitBtn.disabled = vacantRooms.length === 0;
    }
    if (hint) {
      hint.textContent = vacantRooms.length > 0
        ? `${vacantRooms.length} vacant single-seat room(s) available for occupant assignment.`
        : "Register a room under 'Add Room' first before registering an occupant.";
    }

    const tbody = document.getElementById("admin-rooms-tbody");
    if (rooms.length === 0) {
      tbody.innerHTML = `<tr><td colspan="5" class="muted">No rooms registered yet.</td></tr>`;
      return;
    }
    tbody.innerHTML = rooms.map(r => `
      <tr>
        <td>#${r.roomId}</td>
        <td><strong>${esc(r.roomNumber)}</strong></td>
        <td>${esc(r.roomType)}</td>
        <td>${r.capacity} (Single Seat)</td>
        <td>${r.occupantName ? esc(r.occupantName) : '<span class="muted">Vacant</span>'}</td>
      </tr>
    `).join("");
  }

  // ==================================================
  // OCCUPANT VIEW
  // ==================================================

  async function refreshOccupantAll() {
    await Promise.all([
      loadOccupantRooms(),
      loadOccupantComplaints(),
      loadNotifications("occupant-notifications-list")
    ]);
  }

  async function loadOccupantRooms() {
    const data = await api("/api/occupant/rooms");
    const rooms = data.rooms || [];
    const select = document.getElementById("comp-room");
    if (rooms.length === 0) {
      select.innerHTML = `<option value="">No rooms available (ask Admin to add rooms)</option>`;
      return;
    }
    select.innerHTML = rooms.map(r =>
      `<option value="${r.roomId}">Room ${esc(r.roomNumber)} — ${esc(r.roomType)} (Cap: ${r.capacity})</option>`
    ).join("");
  }

  async function loadOccupantComplaints() {
    const data = await api("/api/occupant/complaints");
    const list = data.complaints || [];
    const tbody = document.getElementById("occupant-complaints-tbody");

    if (list.length === 0) {
      tbody.innerHTML = `<tr><td colspan="7" class="muted">You have not submitted any complaints yet.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(c => {
      const resolved = (c.status || "").toLowerCase() === "resolved" || (c.status || "").toLowerCase() === "completed";
      let actions = `<span class="muted">—</span>`;
      if (resolved && c.assignedStaffId) {
        const reviewBtn = c.reviewed
          ? `<span class="badge badge-resolved">Reviewed</span>`
          : `<button class="btn btn-xs btn-primary" data-review="${c.complaintId}">Review</button>`;
        const tipBtn = `<button class="btn btn-xs btn-outline" data-tip="${c.complaintId}">Give Tip</button>`;
        actions = `<div class="actions-cell">${reviewBtn}${tipBtn}</div>`;
      }

      return `
        <tr>
          <td>#${c.complaintId}</td>
          <td>${esc(c.roomNumber)}</td>
          <td>
            <strong>${esc(c.category)}</strong>
            <div class="desc-sub">${esc(c.description)}</div>
            <div class="desc-sub">Created: ${esc(c.createdAt)}</div>
          </td>
          <td>${priorityBadge(c.priority)}</td>
          <td>${statusBadge(c.status)}</td>
          <td>${c.staffName ? esc(c.staffName) : '<span class="muted">Unassigned</span>'}</td>
          <td>${actions}</td>
        </tr>
      `;
    }).join("");
  }

  // ==================================================
  // STAFF VIEW
  // ==================================================

  async function refreshStaffAll() {
    const meData = await api("/api/me");
    state.user = meData.user;
    updateUnreadBadge(state.user.unreadNotifications || 0);
    renderStaffProfile(state.user);
    await Promise.all([
      loadStaffComplaints(),
      loadNotifications("staff-notifications-list")
    ]);
  }

  function renderStaffProfile(u) {
    document.getElementById("staff-profile-bar").innerHTML = [
      { label: "Department", value: u.department || "—" },
      { label: "Experience", value: `${u.experienceYears ?? 0} yrs` },
      { label: "Availability", value: u.availability || "Available" },
      { label: "Average Rating", value: `${u.averageRating ?? "0.00"} (${u.totalReviews ?? 0} reviews)` },
      { label: "Active Tasks", value: u.workload ?? 0 }
    ].map(item => `
      <div class="kpi-card">
        <div class="kpi-label">${esc(item.label)}</div>
        <div class="kpi-value" style="font-size:20px">${esc(item.value)}</div>
      </div>
    `).join("");
  }

  async function loadStaffComplaints() {
    const data = await api("/api/staff/complaints");
    const list = data.complaints || [];
    const tbody = document.getElementById("staff-complaints-tbody");

    if (list.length === 0) {
      tbody.innerHTML = `<tr><td colspan="7" class="muted">No complaints are currently assigned to you.</td></tr>`;
      return;
    }

    tbody.innerHTML = list.map(c => {
      const st = (c.status || "").toLowerCase();
      let action = `<span class="muted">Done</span>`;
      if (st === "assigned") {
        action = `<button class="btn btn-xs btn-primary" data-staff-start="${c.complaintId}">Start Work</button>`;
      } else if (st === "in progress") {
        action = `<button class="btn btn-xs btn-success" data-staff-complete="${c.complaintId}">Mark Resolved</button>`;
      }

      return `
        <tr>
          <td>#${c.complaintId}</td>
          <td>${esc(c.roomNumber)}</td>
          <td>${esc(c.occupantName)}</td>
          <td>
            <strong>${esc(c.category)}</strong>
            <div class="desc-sub">${esc(c.description)}</div>
            <div class="desc-sub">Created: ${esc(c.createdAt)}</div>
          </td>
          <td>${priorityBadge(c.priority)}</td>
          <td>${statusBadge(c.status)}</td>
          <td>${action}</td>
        </tr>
      `;
    }).join("");
  }

  // ==================================================
  // NOTIFICATIONS (SHARED)
  // ==================================================

  async function loadNotifications(containerId) {
    const data = await api(`/api/notifications?unreadOnly=${state.notifUnreadOnly}`);
    updateUnreadBadge(data.unreadCount || 0);
    const list = data.notifications || [];
    const el = document.getElementById(containerId);

    if (list.length === 0) {
      el.innerHTML = `<p class="muted">${state.notifUnreadOnly ? "No unread notifications." : "No notifications yet."}</p>`;
      return;
    }

    el.innerHTML = list.map(n => `
      <div class="notif-item ${n.isRead ? "" : "unread"}">
        <div>
          <div class="notif-meta">
            <strong>[${esc(n.type || "NOTICE")}]</strong> &bull; ${esc(n.createdAt)} ${n.isRead ? "&bull; Read" : "&bull; <strong>Unread</strong>"}
          </div>
          <div>${esc(n.message)}</div>
        </div>
        ${n.isRead ? "" : `<button class="btn btn-xs btn-outline" data-read-notif="${n.notificationId}">Mark Read</button>`}
      </div>
    `).join("");
  }

  function currentNotifContainerId() {
    const role = (state.user?.role || "").toLowerCase();
    if (role === "admin") return "admin-notifications-list";
    if (role === "occupant") return "occupant-notifications-list";
    return "staff-notifications-list";
  }

  // ==================================================
  // MODAL HELPERS (REVIEW & TIP)
  // ==================================================

  function openModal(title, html, wide = false) {
    document.getElementById("modal-title").textContent = title;
    document.getElementById("modal-body").innerHTML = html;
    const card = document.querySelector("#modal-backdrop .modal-card");
    if (card) {
      card.classList.toggle("modal-card-wide", Boolean(wide));
    }
    document.getElementById("modal-backdrop").classList.remove("hidden");
  }

  function closeModal() {
    document.getElementById("modal-backdrop").classList.add("hidden");
    document.getElementById("modal-body").innerHTML = "";
    const card = document.querySelector("#modal-backdrop .modal-card");
    if (card) {
      card.classList.remove("modal-card-wide");
    }
  }

  function openDocsModal() {
    openModal("SiteSphere — Documentation & User Guide", `
      <div class="docs-content">
        <div class="docs-section">
          <h4>What Is SiteSphere?</h4>
          <p>
            <strong>SiteSphere</strong> is a Universal Premises &amp; Facility Management System built with Java and MySQL.
            It replaces manual registers, phone calls, and scattered chats with a centralized portal for managing
            <strong>Hostels, Hospitals, Colleges, Offices, Residential Societies</strong>, and other multi-room properties.
          </p>
          <ul>
            <li><strong>Multi-Premises Isolation:</strong> Each property has its own Premises ID keeping users, rooms, staff, complaints, and analytics completely separate.</li>
            <li><strong>Smart &amp; Thread-Safe Dispatch:</strong> Ranks technicians by availability, rating, experience, and workload, and assigns them safely with database row locking.</li>
            <li><strong>SLA Auto-Escalation &amp; Alerts:</strong> Escalates aging unresolved complaints (<code>Low &rarr; Medium &rarr; High &rarr; Critical</code>) and sends persistent role notifications.</li>
          </ul>
        </div>

        <div class="docs-section">
          <h4>Getting Started (Register Premises &amp; Login)</h4>
          <ol>
            <li><strong>New Facility:</strong> Click the <strong>Register Premises</strong> tab, enter your premises name, address, category, and initial <strong>Admin</strong> credentials, then submit.</li>
            <li><strong>Log In:</strong> On the <strong>Login</strong> tab, select your premises (or enter its <strong>Premises ID</strong>), type your email &amp; password, and click <strong>Login to Portal</strong>.</li>
            <li><em>Note:</em> All accounts are scoped to a Premises ID and require valid email credentials during registration.</li>
          </ol>
        </div>

        <div class="docs-section">
          <h4>Admin Side Guide (Facility Control Center)</h4>
          <ol>
            <li><strong>Step 1 — Add Rooms First:</strong> Open <strong>Rooms &amp; Occupants &rarr; Add Room</strong>. All rooms currently have <strong>single-seat capacity (1)</strong>.</li>
            <li><strong>Step 2 — Register Occupants:</strong> Under <strong>Register Occupant</strong>, select an already-registered <strong>vacant</strong> room to assign the occupant (an occupant cannot be registered without an existing vacant room).</li>
            <li><strong>Step 3 — Register &amp; Sort Staff:</strong> Open <strong>Staff &amp; Sorting</strong> to add maintenance technicians with department and years of experience. Sort/filter staff using Recommendation Score, Rating (Bubble Sort), Experience (Merge Sort), Workload (Selection Sort), or Availability (Insertion Sort).</li>
            <li><strong>Step 4 — Assign Complaints:</strong> Open <strong>Complaints &amp; Assignment</strong>, filter by status, and assign <code>Pending</code> complaints to the best-available staff using <strong>Direct</strong>, <strong>Thread</strong>, or <strong>Runnable</strong> mode.</li>
            <li><strong>Step 5 — Analytics, Escalation &amp; Alerts:</strong> Monitor KPIs and distributions in <strong>Overview &amp; Analytics</strong>, run SLA checks in <strong>Escalation Engine</strong> (default: Critical 6h, High 24h, Medium 72h, Low 120h), and manage alerts in <strong>Notifications</strong>.</li>
          </ol>
        </div>

        <div class="docs-section">
          <h4>User Side Guide — Occupant</h4>
          <ol>
            <li>Log in with the <strong>Premises ID</strong> and credentials created by your Admin.</li>
            <li>Open <strong>Submit Complaint</strong>, verify your registered room, enter Category (e.g. Plumbing, Electrical, Wi-Fi), choose Priority (<code>Low</code>, <code>Medium</code>, <code>High</code>, <code>Critical</code>), and describe the issue.</li>
            <li>Track progress in <strong>My Complaints</strong> (<code>Pending &rarr; Assigned &rarr; In Progress &rarr; Resolved</code>) and check status updates in <strong>Notifications</strong>.</li>
            <li>Once a complaint reaches <strong>Resolved</strong>, submit a <strong>1–5 star Review</strong> and/or an optional <strong>Tip</strong> for the assigned technician.</li>
          </ol>
        </div>

        <div class="docs-section">
          <h4>User Side Guide — Maintenance Staff</h4>
          <ol>
            <li>Log in with your <strong>Premises ID</strong> and Staff credentials to view your live profile stats (Department, Experience, Availability, Rating, Active Tasks).</li>
            <li>Open <strong>Assigned Complaints</strong> to inspect jobs assigned to you and check alerts in <strong>Notifications</strong>.</li>
            <li>Click <strong>Start Work</strong> (<code>Assigned &rarr; In Progress</code>) when beginning repairs, then click <strong>Mark Resolved</strong> (<code>In Progress &rarr; Resolved</code>) upon completion (your availability resets automatically when active tasks reach 0).</li>
          </ol>
        </div>
      </div>
    `, true);
  }

  function openReviewModal(complaintId) {
    openModal(`Submit Review for Complaint #${complaintId}`, `
      <form id="modal-review-form" class="form-stack">
        <div class="form-group">
          <label>Rating (1 to 5)</label>
          <select id="rev-rating" required>
            <option value="5">5 — Excellent</option>
            <option value="4">4 — Good</option>
            <option value="3">3 — Average</option>
            <option value="2">2 — Poor</option>
            <option value="1">1 — Very Poor</option>
          </select>
        </div>
        <div class="form-group">
          <label>Review Comment</label>
          <textarea id="rev-text" rows="3" placeholder="Share your feedback..." required></textarea>
        </div>
        <button type="submit" class="btn btn-primary">Submit Review</button>
      </form>
    `);

    document.getElementById("modal-review-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Submitting...");
      try {
        const res = await api("/api/occupant/reviews", {
          method: "POST",
          body: JSON.stringify({
            complaintId,
            rating: Number(document.getElementById("rev-rating").value),
            reviewText: document.getElementById("rev-text").value.trim()
          })
        });
        showToast(res.message, "success");
        closeModal();
        await loadOccupantComplaints();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });
  }

  function openTipModal(complaintId) {
    openModal(`Give Tip for Complaint #${complaintId}`, `
      <form id="modal-tip-form" class="form-stack">
        <div class="form-group">
          <label>Tip Amount</label>
          <input type="number" id="tip-amount" min="1" step="0.01" placeholder="e.g. 50" required />
        </div>
        <button type="submit" class="btn btn-primary">Send Tip</button>
      </form>
    `);

    document.getElementById("modal-tip-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Sending...");
      try {
        const res = await api("/api/occupant/tips", {
          method: "POST",
          body: JSON.stringify({
            complaintId,
            amount: Number(document.getElementById("tip-amount").value)
          })
        });
        showToast(res.message, "success");
        closeModal();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });
  }

  // ==================================================
  // TAB SWITCHING & EVENT WIRING
  // ==================================================

  function wireTabs(navId, prefix) {
    const nav = document.getElementById(navId);
    nav.addEventListener("click", (e) => {
      const btn = e.target.closest(".subnav-btn");
      if (!btn) return;
      const tab = btn.dataset.tab;
      nav.querySelectorAll(".subnav-btn").forEach(b => b.classList.remove("active"));
      btn.classList.add("active");
      const dashboard = nav.parentElement;
      dashboard.querySelectorAll(".tab-panel").forEach(p => p.classList.add("hidden"));
      document.getElementById(`${prefix}-${tab}`).classList.remove("hidden");
    });
  }

  function switchAuthTab(tabName) {
    document.querySelectorAll("[data-auth-tab]").forEach(b => {
      b.classList.toggle("active", b.dataset.authTab === tabName);
    });
    document.getElementById("login-form").classList.toggle("hidden", tabName !== "login");
    document.getElementById("register-premises-form").classList.toggle("hidden", tabName !== "register");
  }

  function initEvents() {
    document.querySelectorAll("[data-auth-tab]").forEach(btn => {
      btn.addEventListener("click", () => switchAuthTab(btn.dataset.authTab));
    });

    document.getElementById("login-premises-select").addEventListener("change", (e) => {
      if (e.target.value) {
        document.getElementById("login-premises-id").value = e.target.value;
      }
    });

    document.getElementById("login-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Logging in...");
      try {
        const data = await api("/api/login", {
          method: "POST",
          body: JSON.stringify({
            premisesId: Number(document.getElementById("login-premises-id").value),
            email: document.getElementById("login-email").value.trim(),
            password: document.getElementById("login-password").value
          })
        });
        state.token = data.token;
        sessionStorage.setItem("sitesphere_token", data.token);
        showToast(`Welcome, ${data.user.name}!`, "success");
        e.target.reset();
        await enterApp(data.user);
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("register-premises-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const email = document.getElementById("reg-admin-email").value.trim();
      if (!isValidEmail(email)) {
        showToast(EMAIL_RULE_MSG, "error");
        return;
      }
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Registering...");
      try {
        const data = await api("/api/register-premises", {
          method: "POST",
          body: JSON.stringify({
            premisesName: document.getElementById("reg-premises-name").value.trim(),
            address: document.getElementById("reg-address").value.trim(),
            category: document.getElementById("reg-category").value,
            adminName: document.getElementById("reg-admin-name").value.trim(),
            adminEmail: email,
            password: document.getElementById("reg-admin-password").value
          })
        });
        showToast(data.message, "success");
        e.target.reset();
        switchAuthTab("login");
        await loadPremisesDropdown(data.premisesId);
        document.getElementById("login-premises-id").value = data.premisesId;
        document.getElementById("login-email").value = email;
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("btn-logout").addEventListener("click", async () => {
      try {
        await api("/api/logout", { method: "POST" });
      } catch {
        // Ignore network/expired errors on logout
      }
      clearSession();
      showToast("Logged out successfully.", "success");
    });

    document.getElementById("btn-refresh").addEventListener("click", async () => {
      if (!state.user) return;
      try {
        const me = await api("/api/me");
        await enterApp(me.user);
        showToast("Data refreshed.", "success");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    document.getElementById("btn-notif-shortcut").addEventListener("click", () => {
      const role = (state.user?.role || "").toLowerCase();
      const navId = role === "admin" ? "admin-tabs" : role === "occupant" ? "occupant-tabs" : "staff-tabs";
      const btn = document.querySelector(`#${navId} [data-tab="notifications"]`);
      if (btn) btn.click();
    });

    wireTabs("admin-tabs", "admin-tab");
    wireTabs("occupant-tabs", "occupant-tab");
    wireTabs("staff-tabs", "staff-tab");

    document.getElementById("admin-complaint-filter").addEventListener("change", renderAdminComplaints);

    document.getElementById("admin-complaints-tbody").addEventListener("click", async (e) => {
      const btn = e.target.closest("[data-assign]");
      if (!btn) return;
      const complaintId = Number(btn.dataset.assign);
      const mode = btn.dataset.mode;
      setBusy(btn, true, "...");
      try {
        const res = await api("/api/admin/assign", {
          method: "POST",
          body: JSON.stringify({ complaintId, mode })
        });
        showToast(res.message, "success");
        await refreshAdminAll();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("staff-sort-bar").addEventListener("click", async (e) => {
      const btn = e.target.closest("[data-sort]");
      if (!btn) return;
      state.staffSort = btn.dataset.sort;
      document.querySelectorAll("#staff-sort-bar button").forEach(b => {
        b.classList.toggle("btn-primary", b === btn);
        b.classList.toggle("btn-outline", b !== btn);
      });
      await loadAdminStaff();
    });

    document.getElementById("staff-dept-filter").addEventListener("change", async (e) => {
      state.staffDept = e.target.value;
      await loadAdminStaff();
    });

    document.getElementById("register-staff-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const email = document.getElementById("staff-email").value.trim();
      if (!isValidEmail(email)) {
        showToast(EMAIL_RULE_MSG, "error");
        return;
      }
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Saving...");
      try {
        const res = await api("/api/admin/staff", {
          method: "POST",
          body: JSON.stringify({
            name: document.getElementById("staff-name").value.trim(),
            email,
            password: document.getElementById("staff-password").value,
            department: document.getElementById("staff-dept").value.trim(),
            experience: Number(document.getElementById("staff-exp").value)
          })
        });
        showToast(res.message, "success");
        e.target.reset();
        document.getElementById("staff-exp").value = 1;
        await refreshAdminAll();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("add-room-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Adding...");
      try {
        const res = await api("/api/admin/rooms", {
          method: "POST",
          body: JSON.stringify({
            roomNumber: document.getElementById("room-number").value.trim(),
            roomType: document.getElementById("room-type").value.trim(),
            capacity: 1
          })
        });
        showToast(res.message, "success");
        e.target.reset();
        document.getElementById("room-capacity").value = 1;
        await loadAdminRooms();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("register-occupant-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const email = document.getElementById("occ-email").value.trim();
      const roomNumber = document.getElementById("occ-room-number").value.trim();
      if (!isValidEmail(email)) {
        showToast(EMAIL_RULE_MSG, "error");
        return;
      }
      if (!roomNumber) {
        showToast("Please register and select a vacant room first.", "error");
        return;
      }
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Registering...");
      try {
        const res = await api("/api/admin/occupants", {
          method: "POST",
          body: JSON.stringify({
            name: document.getElementById("occ-name").value.trim(),
            email,
            password: document.getElementById("occ-password").value,
            roomNumber
          })
        });
        showToast(res.message, "success");
        e.target.reset();
        await loadAdminRooms();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
        if (state.vacantRoomsCount === 0) {
          btn.disabled = true;
        }
      }
    });

    document.getElementById("btn-run-escalation").addEventListener("click", async (e) => {
      const btn = e.currentTarget;
      setBusy(btn, true, "Scanning...");
      try {
        const res = await api("/api/admin/escalate", { method: "POST" });
        showToast(res.message, "success");
        const box = document.getElementById("esc-last-result");
        box.classList.remove("hidden");
        box.innerHTML = `<strong>${esc(res.message)}</strong>` + (res.details && res.details.length
          ? `<ul style="margin:8px 0 0 18px">${res.details.map(d => `<li>${esc(d)}</li>`).join("")}</ul>`
          : "");
        await refreshAdminAll();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    // Occupant events
    document.getElementById("submit-complaint-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const btn = e.target.querySelector("button[type='submit']");
      setBusy(btn, true, "Submitting...");
      try {
        const res = await api("/api/occupant/complaints", {
          method: "POST",
          body: JSON.stringify({
            roomId: Number(document.getElementById("comp-room").value),
            category: document.getElementById("comp-category").value.trim(),
            priority: document.getElementById("comp-priority").value,
            description: document.getElementById("comp-description").value.trim()
          })
        });
        showToast(res.message, "success");
        e.target.reset();
        await loadOccupantComplaints();
        document.querySelector('#occupant-tabs [data-tab="my-complaints"]').click();
      } catch (err) {
        showToast(err.message, "error");
      } finally {
        setBusy(btn, false);
      }
    });

    document.getElementById("occupant-complaints-tbody").addEventListener("click", (e) => {
      const revBtn = e.target.closest("[data-review]");
      if (revBtn) {
        openReviewModal(Number(revBtn.dataset.review));
        return;
      }
      const tipBtn = e.target.closest("[data-tip]");
      if (tipBtn) {
        openTipModal(Number(tipBtn.dataset.tip));
      }
    });

    // Staff events
    document.getElementById("staff-complaints-tbody").addEventListener("click", async (e) => {
      const startBtn = e.target.closest("[data-staff-start]");
      if (startBtn) {
        setBusy(startBtn, true, "Starting...");
        try {
          const res = await api("/api/staff/start", {
            method: "POST",
            body: JSON.stringify({ complaintId: Number(startBtn.dataset.staffStart) })
          });
          showToast(res.message, "success");
          await refreshStaffAll();
        } catch (err) {
          showToast(err.message, "error");
        } finally {
          setBusy(startBtn, false);
        }
        return;
      }

      const compBtn = e.target.closest("[data-staff-complete]");
      if (compBtn) {
        setBusy(compBtn, true, "Completing...");
        try {
          const res = await api("/api/staff/complete", {
            method: "POST",
            body: JSON.stringify({ complaintId: Number(compBtn.dataset.staffComplete) })
          });
          showToast(res.message, "success");
          await refreshStaffAll();
        } catch (err) {
          showToast(err.message, "error");
        } finally {
          setBusy(compBtn, false);
        }
      }
    });

    // Notification events (delegated across dashboards)
    document.addEventListener("click", async (e) => {
      const filterBtn = e.target.closest(".notif-filter-btn");
      if (filterBtn) {
        state.notifUnreadOnly = filterBtn.dataset.unread === "true";
        document.querySelectorAll(".notif-filter-btn").forEach(b => {
          b.classList.toggle("active", b.dataset.unread === String(state.notifUnreadOnly));
        });
        await loadNotifications(currentNotifContainerId());
        return;
      }

      const markAllBtn = e.target.closest(".btn-mark-all-read");
      if (markAllBtn) {
        try {
          const res = await api("/api/notifications/read-all", { method: "POST" });
          showToast(res.message, "success");
          await loadNotifications(currentNotifContainerId());
        } catch (err) {
          showToast(err.message, "error");
        }
        return;
      }

      const readBtn = e.target.closest("[data-read-notif]");
      if (readBtn) {
        try {
          await api("/api/notifications/read", {
            method: "POST",
            body: JSON.stringify({ notificationId: Number(readBtn.dataset.readNotif) })
          });
          await loadNotifications(currentNotifContainerId());
        } catch (err) {
          showToast(err.message, "error");
        }
      }
    });

    document.getElementById("btn-open-docs").addEventListener("click", openDocsModal);

    document.getElementById("modal-close").addEventListener("click", closeModal);
    document.getElementById("modal-backdrop").addEventListener("click", (e) => {
      if (e.target.id === "modal-backdrop") closeModal();
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && !document.getElementById("modal-backdrop").classList.contains("hidden")) {
        closeModal();
      }
    });
  }

  async function bootstrap() {
    initEvents();
    if (state.token) {
      try {
        const data = await api("/api/me");
        await enterApp(data.user);
        return;
      } catch {
        clearSession();
        return;
      }
    }
    await loadPremisesDropdown();
  }

  bootstrap();
})();
