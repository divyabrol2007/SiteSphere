# SiteSphere — Documentation & Complete User Guide

## 1. What Is SiteSphere?

**SiteSphere** is a **Universal Premises & Facility Management System** built in **Java** and **MySQL**, accessible through both a **Web Portal** (`WebServer.java` + `web/`) and a **Console CLI** (`Main.java`).

It replaces informal, scattered maintenance workflows (paper registers, phone calls, spreadsheets, and chat messages) with a structured, multi-premises platform where **Admins**, **Occupants**, and **Maintenance Staff** collaborate end-to-end:

- **Multi-Premises Isolation:** Supports Hostels, Hospitals, Colleges, Offices, Residential Societies, and Other facilities. Every user, room, staff profile, complaint, and notification is strictly scoped by `premises_id`.
- **Single-Seat Room Tracking & Occupant Binding:** Rooms currently operate with single-seat capacity (`1`), and rooms must be registered before occupants can be assigned to them.
- **Smart & Concurrency-Safe Staff Dispatch:** Ranks available staff using a weighted score (availability `0.40`, rating `0.30`, experience `0.20`, workload `0.10`) and protects assignments with `ReentrantLock` and MySQL row locking (`SELECT ... FOR UPDATE`).
- **Automatic Priority Escalation (SLA):** Evaluates unresolved complaints against configurable hour thresholds in `config/escalation_rules.txt` (`Critical=6`, `High=24`, `Medium=72`, `Low=120`) and promotes overdue tickets (`Low -> Medium -> High -> Critical`).
- **Live Analytics & Persistent Notifications:** Tracks resolution metrics, status/priority breakdowns, staff ratings, tips, and unread notification alerts across all roles.

---

## 2. How to Start SiteSphere

1. Ensure MySQL Server is running on `localhost:3306` and your credentials in `src/Database.java` match your local MySQL server (`sitesphere` database and all 8 tables are created automatically on startup).
2. From `SiteSphere-main`:
   ```powershell
   cd SiteSphere
   .\run-web.bat
   ```
3. Open **http://localhost:8080** in your browser (or click **How to Use & Documentation** right on the login screen for a quick in-app reference).

---

## 3. Getting Started (First-Time Setup & Login)

1. **Register a Premises (Initial Admin Setup):**
   - On the login screen, switch to the **Register Premises** tab.
   - Enter **Premises Name**, **Address**, and **Category** (`Hostel`, `Hospital`, `College`, `Office`, `Residential Society`, or `Other`).
   - Enter the initial **Admin Name**, **Admin Email** (must be valid email credentials), and **Create Password**.
   - Click **Register Premises & Admin**. Note the assigned **Premises ID** (auto-selected on the Login tab).
2. **Log In:**
   - On the **Login** tab, select your premises from the dropdown (or enter the **Premises ID**), enter your **Email** and **Password**, and click **Login to Portal**.

---

## 4. Admin Side User Guide

Admins control the entire operation of their registered premises across six tabs:

### 4.1 Rooms & Occupants (Important Order of Operations)
> **Rule:** Rooms must be registered **before** an occupant can be registered and assigned. All rooms currently have **single-seat capacity (`1`)**.

1. **Add Room:**
   - Enter **Room Number** (e.g., `A-101`) and **Room Type** (e.g., `Single`, `AC Single`).
   - Capacity is locked to `1 (Single Seat)`.
   - Click **Add Room**. The room appears in **Registered Rooms** marked `Vacant`.
2. **Register Occupant:**
   - Enter **Occupant Name**, **Occupant Email** (valid email credentials), and **Password**.
   - Under **Assign Registered Room**, select an existing vacant room from the dropdown (the Register Occupant button remains disabled until at least one vacant room exists).
   - Click **Register Occupant**. The room immediately shows the occupant's name in **Registered Rooms**.

### 4.2 Staff & Sorting
1. **Register Maintenance Staff:**
   - Enter **Name**, **Email**, **Password**, **Department** (e.g., `Electrical`, `Plumbing`), and **Experience (Years)**.
   - New staff default to `Available`, `0.0` rating, and `0` active tasks.
2. **Sort & Filter Staff Directory:**
   - Filter by department using the dropdown.
   - Switch between 5 views/algorithms:
     - **Recommended** (Weighted recommendation score)
     - **Bubble Sort (Rating)**
     - **Merge Sort (Experience)**
     - **Selection Sort (Workload)**
     - **Insertion Sort (Availability)**

### 4.3 Complaints & Assignment
- View all complaints in your premises and filter by status (`All`, `Pending`, `Assigned`, `In Progress`, `Resolved`).
- For any `Pending` complaint, assign the best-available staff member using one of three concurrency modes:
  - **Direct**
  - **Thread**
  - **Runnable**
- Once assigned, the complaint moves to `Assigned`, the technician receives a notification, and their availability updates automatically.

### 4.4 Overview & Analytics
- Displays real-time KPI cards: Total Complaints, Pending, Assigned, In Progress, Resolved, Available Staff, Busy Staff, and Average Rating.
- Displays visual **Complaints by Status** and **Complaints by Priority** breakdowns plus **Operational Summary** metrics (Unresolved Count, Critical Count, High-Rated Staff `>= 4.0`, Most Common Category, Average Resolution Time).

### 4.5 Escalation Engine
- Displays active SLA thresholds loaded from `config/escalation_rules.txt` (default: `Critical: 6h`, `High: 24h`, `Medium: 72h`, `Low: 120h`).
- Lists all **Unresolved Critical Complaints**.
- Click **Run Escalation Check Now** to promote overdue unresolved complaints (`Low -> Medium -> High -> Critical`) and trigger escalation alerts.

### 4.6 Notifications
- View **All** or **Unread Only** alerts (new complaints submitted, priority escalations), mark individual items read, or click **Mark All Read**.

---

## 5. User Side Guide — Occupant

Occupants use the portal to report maintenance issues in their registered room, track repair progress, and review completed work:

1. **Log In:**
   - Log in using the **Premises ID**, **Email**, and **Password** provided by your Admin.
2. **Submit a Complaint (`Submit Complaint` tab):**
   - Your registered room is listed in **Select Room**.
   - Enter **Category** (e.g., `Plumbing`, `Electrical`, `Wi-Fi`, `HVAC`), select **Priority** (`Low`, `Medium`, `High`, `Critical`), and enter a clear **Description**.
   - Click **Submit Complaint**. Admins in your premises are notified automatically.
3. **Track Complaints (`My Complaints` tab):**
   - Monitor live status (`Pending -> Assigned -> In Progress -> Resolved`) and see which staff member is assigned.
4. **Rate & Tip Resolved Work:**
   - Once a complaint status is **Resolved**, click **Review** to submit a `1–5` star rating and feedback comment (one review per complaint; updates the technician's average rating).
   - Optionally click **Give Tip** to send a positive tip amount for the resolved job.
5. **Check Notifications (`Notifications` tab):**
   - Receive automatic alerts whenever assigned staff starts work (`In Progress`) or resolves your complaint (`Resolved`).

---

## 6. User Side Guide — Maintenance Staff

Staff members use the portal to manage their assigned repair queue:

1. **Log In & Profile Summary:**
   - Log in with your **Premises ID** and Staff credentials.
   - View your live top bar stats: **Department**, **Experience**, **Availability**, **Average Rating**, and **Active Tasks**.
2. **Work on Assigned Tasks (`Assigned Complaints` tab):**
   - Click **Start Work** on an `Assigned` complaint to move it to `In Progress` (notifies the occupant).
   - Click **Mark Resolved** on an `In Progress` complaint once finished to move it to `Resolved` (notifies the occupant and resets your availability to `Available` when active tasks drop to `0`).
3. **Check Notifications (`Notifications` tab):**
   - Receive automatic alerts whenever a complaint is assigned to you.
