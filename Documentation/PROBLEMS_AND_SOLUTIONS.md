# What SiteSphere Solves

**SiteSphere** is a Universal Premises & Facility Management System (Java + MySQL) with both a **Web Portal** (`WebServer.java` + `web/`) and a **Console CLI** (`Main.java`). It replaces informal, error-prone facility maintenance workflows—such as paper registers, WhatsApp/chat threads, phone calls, and disconnected spreadsheets—with a structured, accountable, multi-premises platform.

---

## 1. Real-World Problems & How SiteSphere Solves Them

### 1.1 Lost, Forgotten, or Unorganized Maintenance Requests
- **The Problem:** In hostels, offices, campuses, and residential complexes, occupant complaints are often reported verbally or across scattered chats. Requests get lost, lack room details, or have no clear status.
- **How SiteSphere Solves It:**
  - Every complaint is tied to a specific **premises**, **room**, and **occupant** (`complaints` and `rooms` tables in MySQL).
  - Each request follows a clear lifecycle: `Pending` -> `Assigned` -> `In Progress` -> `Resolved`, with timestamps (`created_at`, `updated_at`, `resolved_at`).

### 1.2 Managing Multiple Independent Facilities in One System
- **The Problem:** Organizations managing more than one building or property often mix records together or maintain separate setups for each site.
- **How SiteSphere Solves It:**
  - Supports multi-premises registration across categories (`Hostel`, `Hospital`, `College`, `Office`, `Residential Society`, `Other`).
  - Users, rooms, staff profiles, complaints, and analytics are strictly scoped by `premises_id`, keeping each facility's operations isolated and secure.

### 1.3 Guesswork and Uneven Workloads When Assigning Staff
- **The Problem:** Facility admins frequently assign technicians from memory, leading to overloaded workers, idle staff being overlooked, or lower-rated staff getting critical jobs.
- **How SiteSphere Solves It:**
  - **Smart Staff Recommendation Engine (`StaffCandidate.getScore()`):** Filters for `Available` staff with zero active workload and ranks candidates using availability (`0.40`), normalized rating (`rating / 5.0 * 0.30`), experience (`min(experience, 10) / 10.0 * 0.20`), and workload (`1 / (1 + workload) * 0.10`).
  - **Multi-Criteria Staff Sorting:** Admins can also sort staff by **Rating** (Bubble Sort), **Experience** (Merge Sort), **Workload** (Selection Sort), or **Availability** (Insertion Sort) in both the CLI and Web UI.

### 1.4 Concurrent Assignment Conflicts (Double-Booking Staff)
- **The Problem:** When multiple assignments happen concurrently, the same technician can accidentally be assigned to conflicting tasks at the same time.
- **How SiteSphere Solves It:**
  - Uses thread-safe assignment (`ReentrantLock`) combined with MySQL transactions and row-level locking (`SELECT ... FOR UPDATE`), ensuring a staff member's availability and complaint assignment stay consistent even under concurrent Thread/Runnable execution.

### 1.5 Urgent Issues Sitting Unresolved (Missed SLAs)
- **The Problem:** Low- or medium-priority issues that remain unresolved for days—or critical issues left unattended for hours—often go unnoticed until occupants complain again.
- **How SiteSphere Solves It:**
  - **Configurable Automatic Priority Escalation:** Reads hour thresholds from `config/escalation_rules.txt` (default: `Critical=6`, `High=24`, `Medium=72`, `Low=120`).
  - When an escalation check runs, unresolved complaints exceeding their age threshold (measured from `last_escalated_at` or `created_at`) are promoted (`Low` -> `Medium` -> `High` -> `Critical`), `escalation_count` is incremented, and Admins receive an escalation alert without duplicating repeated alerts for the same stage.

### 1.6 Lack of Visibility & Status Updates Across Stakeholders
- **The Problem:** Occupants do not know whether anyone has seen or started fixing their issue, and staff do not get structured alerts when assigned a new task.
- **How SiteSphere Solves It:**
  - **Persistent Notification Center (`notifications` table):** Automatically sends role-appropriate notifications on 5 key events:
    1. New complaint submitted (notifies Admins)
    2. Staff assigned to a complaint (notifies assigned Staff)
    3. Work started (`Assigned` -> `In Progress`, notifies Occupant)
    4. Complaint resolved (`In Progress` -> `Resolved`, notifies Occupant)
    5. Priority escalated (notifies Admins)
  - Supports unread badge counts, filtering unread notifications, and marking individual or all notifications as read.

### 1.7 No Accountability or Recognition for Staff Performance
- **The Problem:** Without structured post-service feedback, managers cannot tell which technicians consistently deliver good service, and occupants have no way to rate or appreciate good work.
- **How SiteSphere Solves It:**
  - Once a complaint reaches `Resolved`, the occupant can submit a **1–5 star rating and review** (`reviews` table, one review per complaint) and an optional **tip** (`tips` table).
  - Reviews automatically update the technician's `average_rating` and `total_reviews` in `staff_profiles`, feeding back into future assignment recommendations.

### 1.8 No Operational Visibility for Facility Administrators
- **The Problem:** Manual logs make it hard to answer basic management questions like average resolution time, complaint backlog, most frequent issue category, or technician capacity.
- **How SiteSphere Solves It:**
  - **Real-Time Analytics Dashboard (Java Streams):** Computes total, pending, assigned, in-progress, resolved, unresolved, critical, and high-priority counts, available vs. busy staff counts, overall average staff rating, most common complaint category, and average resolution time in hours.

### 1.9 Heavy Infrastructure Requirements
- **The Problem:** Many facility management tools require complex web frameworks, external application servers, or manual database setup.
- **How SiteSphere Solves It:**
  - Automatically creates the `sitesphere` MySQL database, all 8 tables, and conditional schema columns on startup (`Database.initializeDatabase()`).
  - Ships a built-in web portal using Java's standard `com.sun.net.httpserver.HttpServer` (`WebServer.java`) alongside the terminal portal (`Main.java`), requiring only a JDK and MySQL.

---

## 2. Value Delivered by User Role

| Role | Problems Solved for This Role | Key Capabilities |
| :--- | :--- | :--- |
| **Admin** | Eliminates manual dispatching, blind spots, and missed escalations | Register premises/rooms/staff/occupants, assign best-fit staff, run SLA escalations, monitor analytics, and receive alerts |
| **Occupant** | Eliminates unacknowledged complaints and lack of status visibility | Browse rooms, submit prioritized complaints, track live status, receive progress notifications, and submit reviews & tips |
| **Staff** | Eliminates unclear task queues and uncredited performance | View only assigned tasks, start and complete work (`Assigned` -> `In Progress` -> `Resolved`), auto-free availability on completion, and build rating history |

---

## 3. Target Environments

SiteSphere is designed to work across any room-based facility with shared maintenance teams:
- **Hostels & Dormitories:** Plumbing, electrical, Wi-Fi, and room furniture maintenance.
- **Hospitals & Clinics:** Urgent ward/equipment issues backed by priority escalation.
- **Colleges & Campuses:** Classroom, lab, and campus facility upkeep.
- **Offices & Co-working Spaces:** Workspace, HVAC, and IT infrastructure tickets.
- **Residential Societies:** Apartment/common-area complaints with transparent technician ratings.
