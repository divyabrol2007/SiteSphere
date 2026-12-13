import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class Management {

    // Explicit lock protecting staff assignment.
    private static final ReentrantLock assignmentLock = new ReentrantLock();

    static class AssignmentThread extends Thread {

        private final Management management;
        private final int complaintId;
        private final int expectedPremisesId;
        private boolean assigned;

        public AssignmentThread(Management management, int complaintId) {
            this(management, complaintId, -1);
        }

        public AssignmentThread(Management management, int complaintId, int expectedPremisesId) {
            this.management = management;
            this.complaintId = complaintId;
            this.expectedPremisesId = expectedPremisesId;
        }

        @Override
        public void run() {
            ConsoleUI.info(
                    "Assignment running through Thread: "
                            + Thread.currentThread().getName());

            assigned = (expectedPremisesId > 0)
                    ? management.assignBestAvailableStaff(complaintId, expectedPremisesId)
                    : management.assignBestAvailableStaff(complaintId);
        }

        public boolean wasAssigned() {
            return assigned;
        }
    }


    static class AssignmentRunnable implements Runnable {

        private final Management management;
        private final int complaintId;
        private final int expectedPremisesId;
        private boolean assigned;

        public AssignmentRunnable(Management management, int complaintId) {
            this(management, complaintId, -1);
        }

        public AssignmentRunnable(Management management, int complaintId, int expectedPremisesId) {
            this.management = management;
            this.complaintId = complaintId;
            this.expectedPremisesId = expectedPremisesId;
        }

        @Override
        public void run() {
            ConsoleUI.info(
                    "Assignment running through Runnable: "
                            + Thread.currentThread().getName());

            assigned = (expectedPremisesId > 0)
                    ? management.assignBestAvailableStaff(complaintId, expectedPremisesId)
                    : management.assignBestAvailableStaff(complaintId);
        }

        public boolean wasAssigned() {
            return assigned;
        }
    }

    // ==================================================
    // STAFF CANDIDATE CLASS
    // ==================================================

    static class StaffCandidate implements Displayable {

        int userId;
        String name;
        String department;
        int experience;
        String availability;
        double rating;
        int totalReviews;
        int workload;

        StaffCandidate(int userId, String name, String department,
                int experience, String availability,
                double rating, int totalReviews, int workload) {

            this.userId = userId;
            this.name = name;
            this.department = department;
            this.experience = experience;
            this.availability = availability;
            this.rating = rating;
            this.totalReviews = totalReviews;
            this.workload = workload;
        }

        void display() {
            System.out.println(toDisplayCard());
        }

        @Override
        public String toDisplayCard() {
            return String.format(
                    "  Staff #%-4d | %-18s | Dept: %-14s | Exp: %2d yrs%n"
                    + "               | Status: %s | Rating: %.2f (%d reviews) | Active Tasks: %d",
                    userId,
                    truncate(name, 18),
                    truncate(department, 14),
                    experience,
                    ConsoleUI.formatAvailability(availability),
                    rating,
                    totalReviews,
                    workload);
        }

        @Override
        public String toString() {
            return toDisplayCard();
        }

        double getScore() {

            if (!availability.equalsIgnoreCase("Available")) {
                return -1;
            }

            if (workload > 0) {
                return -1;
            }

            double ratingScore = rating / 5.0;
            double experienceScore = Math.min(experience, 10) / 10.0;
            double workloadScore = 1.0 / (1 + workload);

            return 0.40
                    + (ratingScore * 0.30)
                    + (experienceScore * 0.20)
                    + (workloadScore * 0.10);
        }
    }

    // ==================================================
    // COMPLAINT RECORD MODEL
    // ==================================================

    static class ComplaintRecord implements Displayable {

        int complaintId;
        int premisesId;
        int roomId;
        String roomNumber;
        int occupantId;
        String occupantName;
        Integer assignedStaffId;
        String staffName;
        String category;
        String description;
        String priority;
        String status;
        Timestamp createdAt;
        Timestamp updatedAt;
        Timestamp lastEscalatedAt;
        int escalationCount;
        Timestamp resolvedAt;

        ComplaintRecord(
                int complaintId, int premisesId, int roomId, String roomNumber,
                int occupantId, String occupantName, Integer assignedStaffId, String staffName,
                String category, String description, String priority, String status,
                Timestamp createdAt, Timestamp updatedAt, Timestamp lastEscalatedAt,
                int escalationCount, Timestamp resolvedAt) {

            this.complaintId = complaintId;
            this.premisesId = premisesId;
            this.roomId = roomId;
            this.roomNumber = roomNumber;
            this.occupantId = occupantId;
            this.occupantName = occupantName;
            this.assignedStaffId = assignedStaffId;
            this.staffName = staffName;
            this.category = category;
            this.description = description;
            this.priority = priority;
            this.status = status;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.lastEscalatedAt = lastEscalatedAt;
            this.escalationCount = escalationCount;
            this.resolvedAt = resolvedAt;
        }

        Double getResolutionHours() {
            if (createdAt == null || !isCompletedStatus(status)) {
                return null;
            }
            Timestamp end = (resolvedAt != null) ? resolvedAt : updatedAt;
            if (end == null) {
                return null;
            }
            long diffMillis = end.getTime() - createdAt.getTime();
            if (diffMillis < 0) {
                return null;
            }
            return diffMillis / 3600000.0;
        }

        double getReferenceAgeHours() {
            Timestamp ref = (lastEscalatedAt != null) ? lastEscalatedAt : createdAt;
            if (ref == null) {
                return -1.0;
            }
            long diffMillis = System.currentTimeMillis() - ref.getTime();
            return Math.max(0.0, diffMillis / 3600000.0);
        }

        @Override
        public String toDisplayCard() {
            String staffDisplay = (staffName != null && !staffName.isBlank())
                    ? staffName : "Unassigned";
            String createdStr = formatTimestamp(createdAt);
            String escInfo = (escalationCount > 0)
                    ? " | Escalations: " + escalationCount : "";
            return String.format(
                    "  Complaint #%-4d | Room: %-8s | Occupant: %-16s%n"
                    + "  Category        : %-20s | Priority: %s | Status: %s%n"
                    + "  Assigned Staff  : %-20s | Created : %s%s%n"
                    + "  Description     : %s",
                    complaintId,
                    truncate(roomNumber, 8),
                    truncate(occupantName, 16),
                    truncate(category, 20),
                    ConsoleUI.formatPriority(priority),
                    ConsoleUI.formatStatus(status),
                    truncate(staffDisplay, 20),
                    createdStr,
                    escInfo,
                    description);
        }

        @Override
        public String toString() {
            return toDisplayCard();
        }
    }

    // ==================================================
    // NOTIFICATION MODEL
    // ==================================================

    static class NotificationItem implements Displayable {

        int notificationId;
        int userId;
        String message;
        String notificationType;
        boolean isRead;
        Timestamp createdAt;

        NotificationItem(int notificationId, int userId, String message,
                String notificationType, boolean isRead, Timestamp createdAt) {
            this.notificationId = notificationId;
            this.userId = userId;
            this.message = message;
            this.notificationType = notificationType;
            this.isRead = isRead;
            this.createdAt = createdAt;
        }

        @Override
        public String toDisplayCard() {
            String readBadge = isRead
                    ? ConsoleUI.colorize("[READ]  ", ConsoleUI.DIM)
                    : ConsoleUI.colorize("[UNREAD]", ConsoleUI.BRIGHT_YELLOW);
            String typeBadge = ConsoleUI.formatNotificationType(notificationType);
            return String.format(
                    "  #%-4d %s %s  (%s)%n         %s",
                    notificationId,
                    readBadge,
                    typeBadge,
                    formatTimestamp(createdAt),
                    message);
        }

        @Override
        public String toString() {
            return toDisplayCard();
        }
    }

    // ==================================================
    // GENERIC REUSABLE UTILITIES (JAVA GENERICS)
    // ==================================================

    public <T> void displayList(List<T> list) {
        if (list == null || list.isEmpty()) {
            ConsoleUI.warning("No records found to display.");
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            T item = list.get(i);
            if (item instanceof Displayable displayable) {
                System.out.println(displayable.toDisplayCard());
            } else {
                System.out.println("  " + String.valueOf(item));
            }
            if (i < list.size() - 1) {
                ConsoleUI.printThinSeparator();
            }
        }
    }

    public <T extends Displayable> void displayList(
            List<T> list, String sectionTitle, String emptyMessage) {
        ConsoleUI.printSection(sectionTitle);
        if (list == null || list.isEmpty()) {
            ConsoleUI.warning(emptyMessage);
            return;
        }
        displayList(list);
    }

    public <T> List<T> filterList(List<T> list, Predicate<T> predicate) {
        if (list == null) {
            return new ArrayList<>();
        }
        return list.stream()
                .filter(predicate)
                .collect(Collectors.toList());
    }

    public <T> List<T> sortList(List<T> list, Comparator<T> comparator) {
        if (list == null) {
            return new ArrayList<>();
        }
        return list.stream()
                .sorted(comparator)
                .collect(Collectors.toList());
    }

    public <T, K> Map<K, Long> countByKey(
            List<T> list, Function<T, K> classifier) {
        if (list == null) {
            return new LinkedHashMap<>();
        }
        return list.stream()
                .collect(Collectors.groupingBy(classifier, Collectors.counting()));
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return "N/A";
        }
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, Math.max(0, maxLen - 2)) + "..";
    }

    private static String formatTimestamp(Timestamp ts) {
        if (ts == null) {
            return "N/A";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(ts);
    }

    private static boolean isCompletedStatus(String status) {
        return status != null
                && (status.equalsIgnoreCase("Resolved")
                    || status.equalsIgnoreCase("Completed"));
    }

    private static boolean isCriticalPriority(String priority) {
        return priority != null
                && (priority.equalsIgnoreCase("Critical")
                    || priority.equalsIgnoreCase("Emergency"));
    }

    private static String normalizePriority(String priority) {
        if (priority == null) {
            return "Medium";
        }
        String trimmed = priority.trim();
        if (trimmed.equalsIgnoreCase("Low")) return "Low";
        if (trimmed.equalsIgnoreCase("Medium")) return "Medium";
        if (trimmed.equalsIgnoreCase("High")) return "High";
        if (trimmed.equalsIgnoreCase("Critical") || trimmed.equalsIgnoreCase("Emergency")) {
            return "Critical";
        }
        return trimmed;
    }

    // ==================================================
    // 1. REGISTER COMPLAINT
    // ==================================================

    public synchronized int registerComplaint(
            int premisesId,
            int roomId,
            int occupantId,
            String category,
            String description,
            String priority) {

        if (category == null || category.isBlank()
                || description == null || description.isBlank()) {
            ConsoleUI.error("Category and description cannot be empty.");
            return -1;
        }

        String normalizedPriority = normalizePriority(priority);

        // Step 1: Validate room and occupant
        String checkQuery = """
                SELECT r.room_number, u.name AS occupant_name
                FROM rooms r
                JOIN users u
                    ON u.user_id = ?
                    AND u.premises_id = r.premises_id
                    AND u.role = 'Occupant'
                WHERE r.room_id = ?
                AND r.premises_id = ?
                """;

        // Step 2: Insert complaint
        String insertQuery = """
                INSERT INTO complaints
                (premises_id, room_id, occupant_id,
                 category, description, priority, status)
                VALUES (?, ?, ?, ?, ?, ?, 'Pending')
                """;

        try (Connection con = Database.getConnection()) {

            con.setAutoCommit(false);

            try {
                String roomNumber;
                String occupantName;

                try (PreparedStatement checkPS = con.prepareStatement(checkQuery)) {

                    checkPS.setInt(1, occupantId);
                    checkPS.setInt(2, roomId);
                    checkPS.setInt(3, premisesId);

                    try (ResultSet rs = checkPS.executeQuery()) {

                        if (!rs.next()) {
                            ConsoleUI.error(
                                    "Invalid Room ID or room does not belong to your premises!");
                            con.rollback();
                            return -1;
                        }
                        roomNumber = rs.getString("room_number");
                        occupantName = rs.getString("occupant_name");
                    }
                }

                int complaintId = -1;

                try (PreparedStatement ps = con.prepareStatement(
                        insertQuery, Statement.RETURN_GENERATED_KEYS)) {

                    ps.setInt(1, premisesId);
                    ps.setInt(2, roomId);
                    ps.setInt(3, occupantId);
                    ps.setString(4, category.trim());
                    ps.setString(5, description.trim());
                    ps.setString(6, normalizedPriority);

                    ps.executeUpdate();

                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (rs.next()) {
                            complaintId = rs.getInt(1);
                        }
                    }
                }

                if (complaintId > 0) {
                    String msg = String.format(
                            "New %s Complaint #%d submitted by %s for Room %s (%s).",
                            normalizedPriority, complaintId, occupantName, roomNumber, category.trim());
                    notifyAdmins(con, premisesId, msg, "NEW_COMPLAINT");
                    con.commit();

                    ConsoleUI.success("Complaint registered successfully! Complaint ID: #" + complaintId);
                    return complaintId;
                }

                con.rollback();

            } catch (SQLException e) {
                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            ConsoleUI.error("Complaint registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 2. FETCH & DISPLAY COMPLAINTS
    // ==================================================

    private List<ComplaintRecord> fetchComplaints(int premisesId) {
        return fetchComplaintsFiltered(premisesId, null, null);
    }

    private List<ComplaintRecord> fetchComplaintsFiltered(
            int premisesId, Integer occupantId, Integer staffId) {

        List<ComplaintRecord> list = new ArrayList<>();

        StringBuilder sql = new StringBuilder("""
                SELECT c.*, r.room_number,
                       u.name AS occupant_name,
                       s.name AS staff_name
                FROM complaints c
                JOIN rooms r
                    ON c.room_id = r.room_id
                JOIN users u
                    ON c.occupant_id = u.user_id
                LEFT JOIN users s
                    ON c.assigned_staff_id = s.user_id
                WHERE c.premises_id = ?
                """);

        if (occupantId != null) {
            sql.append(" AND c.occupant_id = ? ");
        }
        if (staffId != null) {
            sql.append(" AND c.assigned_staff_id = ? ");
        }
        sql.append(" ORDER BY c.created_at DESC ");

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql.toString())) {

            int idx = 1;
            ps.setInt(idx++, premisesId);
            if (occupantId != null) {
                ps.setInt(idx++, occupantId);
            }
            if (staffId != null) {
                ps.setInt(idx++, staffId);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Integer assignedId = (rs.getObject("assigned_staff_id") != null)
                            ? rs.getInt("assigned_staff_id") : null;
                    int escCount = 0;
                    try {
                        escCount = rs.getInt("escalation_count");
                    } catch (SQLException ignored) {
                        // Safe fallback if optional column is absent
                    }
                    Timestamp lastEsc = null;
                    try {
                        lastEsc = rs.getTimestamp("last_escalated_at");
                    } catch (SQLException ignored) {
                    }
                    Timestamp resolvedAt = null;
                    try {
                        resolvedAt = rs.getTimestamp("resolved_at");
                    } catch (SQLException ignored) {
                    }

                    list.add(new ComplaintRecord(
                            rs.getInt("complaint_id"),
                            rs.getInt("premises_id"),
                            rs.getInt("room_id"),
                            rs.getString("room_number"),
                            rs.getInt("occupant_id"),
                            rs.getString("occupant_name"),
                            assignedId,
                            rs.getString("staff_name"),
                            rs.getString("category"),
                            rs.getString("description"),
                            rs.getString("priority"),
                            rs.getString("status"),
                            rs.getTimestamp("created_at"),
                            rs.getTimestamp("updated_at"),
                            lastEsc,
                            escCount,
                            resolvedAt));
                }
            }

        } catch (SQLException e) {
            ConsoleUI.error("Unable to fetch complaints: " + e.getMessage());
        }

        return list;
    }

    public void displayComplaints(int premisesId) {
        List<ComplaintRecord> complaints = fetchComplaints(premisesId);
        displayList(complaints, "ALL PREMISES COMPLAINTS", "No complaints registered for this premises yet.");
    }

    public void displayOccupantComplaints(int premisesId, int occupantId) {
        List<ComplaintRecord> complaints = fetchComplaintsFiltered(premisesId, occupantId, null);
        displayList(complaints, "MY SUBMITTED COMPLAINTS", "You have not submitted any complaints yet.");
    }

    public void displayStaffComplaints(int premisesId, int staffId) {
        List<ComplaintRecord> complaints = fetchComplaintsFiltered(premisesId, null, staffId);
        displayList(complaints, "MY ASSIGNED COMPLAINTS", "No complaints are currently assigned to you.");
    }

    // ==================================================
    // 3. FETCH STAFF DETAILS
    // ==================================================

    private ArrayList<StaffCandidate> fetchStaff(int premisesId) {

        ArrayList<StaffCandidate> staffList = new ArrayList<>();

        String query = """
                SELECT
                    u.user_id,
                    u.name,
                    sp.department,
                    sp.experience_years,
                    sp.availability,
                    sp.average_rating,
                    sp.total_reviews,
                    (
                        SELECT COUNT(*)
                        FROM complaints c
                        WHERE c.assigned_staff_id = u.user_id
                        AND c.status IN ('Assigned', 'In Progress')
                    ) AS workload
                FROM users u
                JOIN staff_profiles sp
                    ON u.user_id = sp.user_id
                WHERE u.premises_id = ?
                AND u.role = 'Staff'
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setInt(1, premisesId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {

                    StaffCandidate staff = new StaffCandidate(
                            rs.getInt("user_id"),
                            rs.getString("name"),
                            rs.getString("department"),
                            rs.getInt("experience_years"),
                            rs.getString("availability"),
                            rs.getDouble("average_rating"),
                            rs.getInt("total_reviews"),
                            rs.getInt("workload"));

                    staffList.add(staff);
                }
            }

        } catch (SQLException e) {
            ConsoleUI.error("Unable to fetch staff profiles: " + e.getMessage());
        }

        return staffList;
    }

    // ==================================================
    // 4. RECOMMEND STAFF
    // ==================================================

    public void recommendStaff(int premisesId) {

        ArrayList<StaffCandidate> staffList = fetchStaff(premisesId);

        // Insertion sort by recommendation score.
        for (int i = 1; i < staffList.size(); i++) {

            StaffCandidate key = staffList.get(i);
            int j = i - 1;

            while (j >= 0 &&
                    staffList.get(j).getScore() < key.getScore()) {

                staffList.set(j + 1, staffList.get(j));
                j--;
            }

            staffList.set(j + 1, key);
        }

        ConsoleUI.printSection("STAFF RECOMMENDATIONS");

        boolean found = false;

        for (StaffCandidate staff : staffList) {

            if (staff.getScore() >= 0) {

                staff.display();

                ConsoleUI.highlight(String.format(
                        "  Recommendation Score: %.2f",
                        staff.getScore()));
                ConsoleUI.printThinSeparator();

                found = true;
            }
        }

        if (!found) {
            ConsoleUI.warning("No available staff members found.");
        }
    }

    // ==================================================
    // 5. AUTOMATIC STAFF ASSIGNMENT
    // ==================================================

    public boolean assignBestAvailableStaff(int complaintId) {
        return assignBestAvailableStaff(complaintId, -1);
    }

    public boolean assignBestAvailableStaff(int complaintId, int expectedPremisesId) {

        assignmentLock.lock();

        try {

            try (Connection con = Database.getConnection()) {

                con.setAutoCommit(false);

                try {

                    // Find premises, status, and details of the complaint.
                    int premisesId;
                    String category;
                    String priority;
                    String roomNumber;

                    String complaintQuery = """
                            SELECT c.premises_id, c.status, c.category, c.priority, r.room_number
                            FROM complaints c
                            JOIN rooms r ON c.room_id = r.room_id
                            WHERE c.complaint_id = ?
                            FOR UPDATE
                            """;

                    try (PreparedStatement ps = con.prepareStatement(complaintQuery)) {

                        ps.setInt(1, complaintId);

                        try (ResultSet rs = ps.executeQuery()) {

                            if (!rs.next()) {
                                ConsoleUI.error("Complaint not found.");
                                con.rollback();
                                return false;
                            }

                            premisesId = rs.getInt("premises_id");
                            if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                                ConsoleUI.error("Unauthorized: Complaint does not belong to your premises.");
                                con.rollback();
                                return false;
                            }

                            if (!rs.getString("status")
                                    .equalsIgnoreCase("Pending")) {

                                ConsoleUI.warning(
                                        "Complaint is not pending.");

                                con.rollback();
                                return false;
                            }

                            category = rs.getString("category");
                            priority = rs.getString("priority");
                            roomNumber = rs.getString("room_number");
                        }
                    }

                    // Fetch and rank available staff.
                    ArrayList<StaffCandidate> staffList = fetchStaff(premisesId);

                    for (int i = 1; i < staffList.size(); i++) {

                        StaffCandidate key = staffList.get(i);
                        int j = i - 1;

                        while (j >= 0 &&
                                staffList.get(j).getScore() < key.getScore()) {

                            staffList.set(j + 1, staffList.get(j));
                            j--;
                        }

                        staffList.set(j + 1, key);
                    }

                    // Try assigning the highest-ranked candidate.
                    for (StaffCandidate staff : staffList) {

                        if (staff.getScore() < 0) {
                            continue;
                        }

                        // Conditional update prevents double allocation.
                        String staffQuery = """
                                UPDATE staff_profiles
                                SET availability = 'Busy'
                                WHERE user_id = ?
                                AND availability = 'Available'
                                """;

                        try (PreparedStatement ps = con.prepareStatement(staffQuery)) {

                            ps.setInt(1, staff.userId);

                            if (ps.executeUpdate() == 0) {
                                continue;
                            }
                        }

                        String assignQuery = """
                                UPDATE complaints
                                SET assigned_staff_id = ?,
                                    status = 'Assigned'
                                WHERE complaint_id = ?
                                AND status = 'Pending'
                                AND assigned_staff_id IS NULL
                                """;

                        try (PreparedStatement ps = con.prepareStatement(assignQuery)) {

                            ps.setInt(1, staff.userId);
                            ps.setInt(2, complaintId);

                            if (ps.executeUpdate() == 1) {

                                String msg = String.format(
                                        "You have been assigned to Complaint #%d (%s, Priority: %s) in Room %s.",
                                        complaintId, category, priority, roomNumber);
                                createNotification(con, staff.userId, msg, "ASSIGNMENT");

                                con.commit();

                                ConsoleUI.success(
                                        "Staff assigned successfully! Assigned Staff: " + staff.name);

                                return true;
                            }
                        }

                        // Undo candidate update before trying another.
                        con.rollback();
                        con.setAutoCommit(false);

                        // Re-lock and verify complaint is still pending.
                        try (PreparedStatement ps = con.prepareStatement(complaintQuery)) {

                            ps.setInt(1, complaintId);

                            try (ResultSet rs = ps.executeQuery()) {

                                if (!rs.next() ||
                                        !rs.getString("status")
                                                .equalsIgnoreCase("Pending")) {

                                    con.rollback();
                                    return false;
                                }
                            }
                        }
                    }

                    con.rollback();

                    ConsoleUI.warning(
                            "No available staff member could be assigned.");

                    return false;

                } catch (SQLException e) {

                    con.rollback();
                    throw e;
                }

            } catch (SQLException e) {

                ConsoleUI.error("Staff assignment failed: " + e.getMessage());
            }

            return false;

        } finally {

            assignmentLock.unlock();
        }
    }

    // ==================================================
    // START ASSIGNMENT USING THREAD CLASS
    // ==================================================

    public boolean assignUsingThread(int complaintId) {
        return assignUsingThread(complaintId, -1);
    }

    public boolean assignUsingThread(int complaintId, int expectedPremisesId) {

        AssignmentThread worker = new AssignmentThread(this, complaintId, expectedPremisesId);

        worker.start();

        try {
            worker.join();

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();
            ConsoleUI.error("Thread execution interrupted.");

            return false;
        }

        return worker.wasAssigned();
    }

    // ==================================================
    // START ASSIGNMENT USING RUNNABLE
    // ==================================================

    public boolean assignUsingRunnable(int complaintId) {
        return assignUsingRunnable(complaintId, -1);
    }

    public boolean assignUsingRunnable(int complaintId, int expectedPremisesId) {

        AssignmentRunnable task = new AssignmentRunnable(this, complaintId, expectedPremisesId);

        Thread worker = new Thread(
                task,
                "SiteSphere-Runnable-Assignment");

        worker.start();

        try {
            worker.join();

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();
            ConsoleUI.error("Thread execution interrupted.");

            return false;
        }

        return task.wasAssigned();
    }

    // ==================================================
    // 6. START COMPLAINT
    // ==================================================

    public void startComplaint(int complaintId) {
        startComplaint(complaintId, -1, -1);
    }

    public void startComplaint(int complaintId, int staffId, int expectedPremisesId) {

        String selectQuery = """
                SELECT premises_id, occupant_id, assigned_staff_id, category, status
                FROM complaints
                WHERE complaint_id = ?
                FOR UPDATE
                """;

        String updateQuery = """
                UPDATE complaints
                SET status = 'In Progress'
                WHERE complaint_id = ?
                AND status = 'Assigned'
                """;

        try (Connection con = Database.getConnection()) {

            con.setAutoCommit(false);

            try {
                int occupantId;
                String category;

                try (PreparedStatement ps = con.prepareStatement(selectQuery)) {
                    ps.setInt(1, complaintId);

                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            ConsoleUI.error("Complaint not found.");
                            con.rollback();
                            return;
                        }

                        int premisesId = rs.getInt("premises_id");
                        Integer assignedStaff = (rs.getObject("assigned_staff_id") != null)
                                ? rs.getInt("assigned_staff_id") : null;
                        String status = rs.getString("status");

                        if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                            ConsoleUI.error("Unauthorized: Complaint belongs to a different premises.");
                            con.rollback();
                            return;
                        }

                        if (staffId > 0 && (assignedStaff == null || assignedStaff != staffId)) {
                            ConsoleUI.error("Unauthorized: You can only start complaints assigned to you.");
                            con.rollback();
                            return;
                        }

                        if (!"Assigned".equalsIgnoreCase(status)) {
                            ConsoleUI.warning("Complaint cannot be started (current status: " + status + ").");
                            con.rollback();
                            return;
                        }

                        occupantId = rs.getInt("occupant_id");
                        category = rs.getString("category");
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(updateQuery)) {
                    ps.setInt(1, complaintId);
                    if (ps.executeUpdate() > 0) {
                        String msg = String.format(
                                "Maintenance work has started on your Complaint #%d (%s).",
                                complaintId, category);
                        createNotification(con, occupantId, msg, "STATUS_UPDATE");
                        con.commit();
                        ConsoleUI.success("Maintenance work started.");
                    } else {
                        con.rollback();
                        ConsoleUI.warning("Complaint cannot be started.");
                    }
                }

            } catch (SQLException e) {
                con.rollback();
                throw e;
            }

        } catch (SQLException e) {
            ConsoleUI.error("Failed to start complaint: " + e.getMessage());
        }
    }

    // ==================================================
    // 7. COMPLETE COMPLAINT
    // ==================================================

    public void completeComplaint(int complaintId) {
        completeComplaint(complaintId, -1, -1);
    }

    public void completeComplaint(int complaintId, int expectedStaffId, int expectedPremisesId) {

        String query = """
                UPDATE complaints
                SET status = 'Resolved',
                    resolved_at = CURRENT_TIMESTAMP
                WHERE complaint_id = ?
                AND status = 'In Progress'
                """;

        try (Connection con = Database.getConnection()) {

            con.setAutoCommit(false);

            try {

                int staffId;
                int occupantId;
                String category;

                // Find assigned staff & occupant.
                String findQuery = """
                        SELECT premises_id, occupant_id, assigned_staff_id, category
                        FROM complaints
                        WHERE complaint_id = ?
                        FOR UPDATE
                        """;

                try (PreparedStatement ps = con.prepareStatement(findQuery)) {

                    ps.setInt(1, complaintId);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (!rs.next() ||
                                rs.getObject("assigned_staff_id") == null) {

                            ConsoleUI.error(
                                    "Complaint or assigned staff not found.");

                            con.rollback();
                            return;
                        }

                        int premisesId = rs.getInt("premises_id");
                        staffId = rs.getInt("assigned_staff_id");
                        occupantId = rs.getInt("occupant_id");
                        category = rs.getString("category");

                        if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                            ConsoleUI.error("Unauthorized: Complaint belongs to a different premises.");
                            con.rollback();
                            return;
                        }

                        if (expectedStaffId > 0 && staffId != expectedStaffId) {
                            ConsoleUI.error("Unauthorized: You can only complete complaints assigned to you.");
                            con.rollback();
                            return;
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(query)) {

                    ps.setInt(1, complaintId);

                    if (ps.executeUpdate() == 0) {

                        ConsoleUI.warning(
                                "Complaint must be in progress first.");

                        con.rollback();
                        return;
                    }
                }

                // Check whether staff has other active tasks.
                String workloadQuery = """
                        SELECT COUNT(*)
                        FROM complaints
                        WHERE assigned_staff_id = ?
                        AND status IN ('Assigned', 'In Progress')
                        """;

                int activeTasks;

                try (PreparedStatement ps = con.prepareStatement(workloadQuery)) {

                    ps.setInt(1, staffId);

                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        activeTasks = rs.getInt(1);
                    }
                }

                // Make staff available if no active tasks remain.
                if (activeTasks == 0) {

                    String updateStaff = """
                            UPDATE staff_profiles
                            SET availability = 'Available'
                            WHERE user_id = ?
                            AND availability = 'Busy'
                            """;

                    try (PreparedStatement ps = con.prepareStatement(updateStaff)) {

                        ps.setInt(1, staffId);
                        ps.executeUpdate();
                    }
                }

                String msg = String.format(
                        "Your Complaint #%d (%s) has been resolved! You may now submit a review or tip.",
                        complaintId, category);
                createNotification(con, occupantId, msg, "COMPLAINT_RESOLVED");

                con.commit();

                ConsoleUI.success(
                        "Complaint resolved successfully!");

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {
            ConsoleUI.error("Failed to complete complaint: " + e.getMessage());
        }
    }

    // ==================================================
    // 8. ADD REVIEW
    // ==================================================

    public void addReview(int complaintId, int occupantId,
            double rating, String reviewText) {

        if (rating < 1 || rating > 5) {
            ConsoleUI.error("Rating must be between 1 and 5.");
            return;
        }

        if (reviewText == null || reviewText.isBlank()) {
            ConsoleUI.error("Review text cannot be empty.");
            return;
        }

        String findQuery = """
                SELECT assigned_staff_id
                FROM complaints
                WHERE complaint_id = ?
                AND occupant_id = ?
                AND status = 'Resolved'
                """;

        String insertQuery = """
                INSERT INTO reviews
                (complaint_id, occupant_id, staff_id, rating, review_text)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (Connection con = Database.getConnection()) {

            con.setAutoCommit(false);

            try {

                int staffId;

                try (PreparedStatement ps = con.prepareStatement(findQuery)) {

                    ps.setInt(1, complaintId);
                    ps.setInt(2, occupantId);

                    try (ResultSet rs = ps.executeQuery()) {

                        if (!rs.next() ||
                                rs.getObject("assigned_staff_id") == null) {

                            ConsoleUI.error(
                                    "Review not allowed for this complaint (must be yours and Resolved).");

                            con.rollback();
                            return;
                        }

                        staffId = rs.getInt("assigned_staff_id");
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(insertQuery)) {

                    ps.setInt(1, complaintId);
                    ps.setInt(2, occupantId);
                    ps.setInt(3, staffId);
                    ps.setDouble(4, rating);
                    ps.setString(5, reviewText.trim());

                    ps.executeUpdate();
                }

                // Update staff's average rating.
                String updateRating = """
                        UPDATE staff_profiles
                        SET average_rating =
                            ((average_rating * total_reviews) + ?)
                            / (total_reviews + 1),
                            total_reviews = total_reviews + 1
                        WHERE user_id = ?
                        """;

                try (PreparedStatement ps = con.prepareStatement(updateRating)) {

                    ps.setDouble(1, rating);
                    ps.setInt(2, staffId);

                    ps.executeUpdate();
                }

                con.commit();

                ConsoleUI.success("Review submitted successfully!");

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            ConsoleUI.error(
                    "Review submission failed. A review may already exist for this complaint.");
        }
    }

    // ==================================================
    // 9. ADD OPTIONAL TIP
    // ==================================================

    public void addTip(int complaintId, int occupantId, double amount) {

        if (amount <= 0) {
            ConsoleUI.error("Tip amount must be positive.");
            return;
        }

        String query = """
                INSERT INTO tips
                (complaint_id, occupant_id, staff_id, amount)
                SELECT complaint_id, occupant_id,
                       assigned_staff_id, ?
                FROM complaints
                WHERE complaint_id = ?
                AND occupant_id = ?
                AND status = 'Resolved'
                AND assigned_staff_id IS NOT NULL
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setDouble(1, amount);
            ps.setInt(2, complaintId);
            ps.setInt(3, occupantId);

            if (ps.executeUpdate() > 0) {
                ConsoleUI.success("Tip recorded successfully!");
            } else {
                ConsoleUI.error(
                        "Tip cannot be recorded for this complaint (must be yours and Resolved).");
            }

        } catch (SQLException e) {
            ConsoleUI.error("Failed to record tip: " + e.getMessage());
        }
    }

    // ==================================================
    // 10. BUBBLE SORT - RATING
    // ==================================================

    public void sortStaffByRating(int premisesId) {

        ArrayList<StaffCandidate> list = fetchStaff(premisesId);

        for (int i = 0; i < list.size() - 1; i++) {

            for (int j = 0; j < list.size() - i - 1; j++) {

                if (list.get(j).rating < list.get(j + 1).rating) {

                    StaffCandidate temp = list.get(j);

                    list.set(j, list.get(j + 1));
                    list.set(j + 1, temp);
                }
            }
        }

        displayList(list, "STAFF SORTED BY RATING (BUBBLE SORT)", "No staff members registered.");
    }

    // ==================================================
    // 11. SELECTION SORT - WORKLOAD
    // ==================================================

    public void sortStaffByWorkload(int premisesId) {

        ArrayList<StaffCandidate> list = fetchStaff(premisesId);

        for (int i = 0; i < list.size() - 1; i++) {

            int minIndex = i;

            for (int j = i + 1; j < list.size(); j++) {

                if (list.get(j).workload < list.get(minIndex).workload) {

                    minIndex = j;
                }
            }

            StaffCandidate temp = list.get(i);

            list.set(i, list.get(minIndex));
            list.set(minIndex, temp);
        }

        displayList(list, "STAFF SORTED BY WORKLOAD (SELECTION SORT)", "No staff members registered.");
    }

    // ==================================================
    // 12. INSERTION SORT - AVAILABILITY
    // ==================================================

    private int availabilityRank(String availability) {

        if (availability.equalsIgnoreCase("Available")) {
            return 1;
        }

        if (availability.equalsIgnoreCase("Busy")) {
            return 2;
        }

        return 3;
    }

    public void sortStaffByAvailability(int premisesId) {

        ArrayList<StaffCandidate> list = fetchStaff(premisesId);

        for (int i = 1; i < list.size(); i++) {

            StaffCandidate key = list.get(i);
            int j = i - 1;

            while (j >= 0 &&
                    availabilityRank(list.get(j).availability) > availabilityRank(key.availability)) {

                list.set(j + 1, list.get(j));
                j--;
            }

            list.set(j + 1, key);
        }

        displayList(list, "STAFF SORTED BY AVAILABILITY (INSERTION SORT)", "No staff members registered.");
    }

    // ==================================================
    // 13. MERGE SORT - EXPERIENCE
    // ==================================================

    public void sortStaffByExperience(int premisesId) {

        ArrayList<StaffCandidate> list = fetchStaff(premisesId);

        mergeSort(list, 0, list.size() - 1);

        displayList(list, "STAFF SORTED BY EXPERIENCE (MERGE SORT)", "No staff members registered.");
    }

    private void mergeSort(ArrayList<StaffCandidate> list,
            int left, int right) {

        if (left >= right) {
            return;
        }

        int mid = left + (right - left) / 2;

        mergeSort(list, left, mid);
        mergeSort(list, mid + 1, right);

        merge(list, left, mid, right);
    }

    private void merge(ArrayList<StaffCandidate> list,
            int left, int mid, int right) {

        ArrayList<StaffCandidate> temp = new ArrayList<>();

        int i = left;
        int j = mid + 1;

        while (i <= mid && j <= right) {

            if (list.get(i).experience >= list.get(j).experience) {

                temp.add(list.get(i));
                i++;

            } else {

                temp.add(list.get(j));
                j++;
            }
        }

        while (i <= mid) {
            temp.add(list.get(i));
            i++;
        }

        while (j <= right) {
            temp.add(list.get(j));
            j++;
        }

        for (int k = 0; k < temp.size(); k++) {
            list.set(left + k, temp.get(k));
        }
    }

    // ==================================================
    // 14. REGISTER NEW PREMISES
    // ==================================================

    public int registerPremises(String name, String address,
            String category) {

        if (name == null || name.isBlank()
                || address == null || address.isBlank()) {
            ConsoleUI.error("Premises name and address cannot be empty.");
            return -1;
        }

        String query = """
                INSERT INTO premises
                (premises_name, address, category)
                VALUES (?, ?, ?)
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(
                        query, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, name.trim());
            ps.setString(2, address.trim());
            ps.setString(3, category);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    int premisesId = rs.getInt(1);

                    ConsoleUI.success(
                            "Premises registered successfully! Premises ID: " + premisesId);

                    return premisesId;
                }
            }

        } catch (SQLException e) {

            ConsoleUI.error("Premises registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 15. REGISTER ADMIN OR OCCUPANT
    // ==================================================

    public int registerUser(int premisesId, String name,
            String email, String password,
            String role) {

        if (!role.equalsIgnoreCase("Admin")
                && !role.equalsIgnoreCase("Occupant")) {

            ConsoleUI.error("Invalid user role.");
            return -1;
        }

        if (name == null || name.isBlank()
                || email == null || email.isBlank()
                || password == null || password.isBlank()) {
            ConsoleUI.error("Name, email, and password are required.");
            return -1;
        }

        String query = """
                INSERT INTO users
                (premises_id, name, email, password, role)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(
                        query, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, premisesId);
            ps.setString(2, name.trim());
            ps.setString(3, email.trim());
            ps.setString(4, password);
            ps.setString(5, role);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {

                if (rs.next()) {

                    int userId = rs.getInt(1);

                    ConsoleUI.success(
                            role + " registered successfully! User ID: " + userId);

                    return userId;
                }
            }

        } catch (SQLException e) {

            ConsoleUI.error("User registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 16. ADD ROOM
    // ==================================================

    public boolean addRoom(int premisesId, String roomNumber,
            String roomType, int capacity) {

        if (roomNumber == null || roomNumber.isBlank()
                || roomType == null || roomType.isBlank()) {
            ConsoleUI.error("Room number and room type are required.");
            return false;
        }

        if (capacity <= 0) {

            ConsoleUI.error(
                    "Capacity must be greater than zero.");

            return false;
        }

        String query = """
                INSERT INTO rooms
                (premises_id, room_number, room_type, capacity)
                VALUES (?, ?, ?, ?)
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setInt(1, premisesId);
            ps.setString(2, roomNumber.trim());
            ps.setString(3, roomType.trim());
            ps.setInt(4, capacity);

            ps.executeUpdate();

            ConsoleUI.success("Room added successfully!");

            return true;

        } catch (SQLException e) {

            ConsoleUI.error("Room could not be added: " + e.getMessage());
        }

        return false;
    }

    // ==================================================
    // 17. REGISTER STAFF
    // ==================================================

    public int registerStaff(int premisesId, String name,
            String email, String password,
            String department, int experience) {

        if (name == null || name.isBlank()
                || email == null || email.isBlank()
                || password == null || password.isBlank()
                || department == null || department.isBlank()) {
            ConsoleUI.error("All staff registration fields are required.");
            return -1;
        }

        if (experience < 0) {

            ConsoleUI.error(
                    "Experience cannot be negative.");

            return -1;
        }

        String userQuery = """
                INSERT INTO users
                (premises_id, name, email, password, role)
                VALUES (?, ?, ?, ?, 'Staff')
                """;

        String staffQuery = """
                INSERT INTO staff_profiles
                (user_id, department, experience_years,
                 availability, average_rating, total_reviews)
                VALUES (?, ?, ?, 'Available', 0.0, 0)
                """;

        try (Connection con = Database.getConnection()) {

            con.setAutoCommit(false);

            try {

                int staffId;

                // Insert staff into users table.
                try (PreparedStatement ps = con.prepareStatement(
                        userQuery, Statement.RETURN_GENERATED_KEYS)) {

                    ps.setInt(1, premisesId);
                    ps.setString(2, name.trim());
                    ps.setString(3, email.trim());
                    ps.setString(4, password);

                    ps.executeUpdate();

                    try (ResultSet rs = ps.getGeneratedKeys()) {

                        if (!rs.next()) {

                            con.rollback();
                            return -1;
                        }

                        staffId = rs.getInt(1);
                    }
                }

                // Insert staff-specific information.
                try (PreparedStatement ps = con.prepareStatement(staffQuery)) {

                    ps.setInt(1, staffId);
                    ps.setString(2, department.trim());
                    ps.setInt(3, experience);

                    ps.executeUpdate();
                }

                con.commit();

                ConsoleUI.success("Staff registered successfully! Staff ID: " + staffId);

                return staffId;

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            ConsoleUI.error("Staff registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 18. LOGIN USER
    // ==================================================

    public User loginUser(String email, String password,
            int premisesId) {

        if (email == null || email.isBlank() || password == null) {
            ConsoleUI.error("Email and password are required.");
            return null;
        }

        String query = """
                SELECT user_id, name, email, password, role
                FROM users
                WHERE email = ?
                AND password = ?
                AND premises_id = ?
                """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setString(1, email.trim());
            ps.setString(2, password);
            ps.setInt(3, premisesId);

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {

                    ConsoleUI.error("Invalid login details.");
                    return null;
                }

                int userId = rs.getInt("user_id");
                String name = rs.getString("name");
                String userEmail = rs.getString("email");
                String userPassword = rs.getString("password");
                String role = rs.getString("role");

                if (role.equalsIgnoreCase("Admin")) {

                    return new Admin(
                            userId, name, userEmail, userPassword);
                }

                if (role.equalsIgnoreCase("Occupant")) {

                    return new Occupant(
                            userId, name, userEmail, userPassword);
                }

                if (role.equalsIgnoreCase("Staff")) {

                    String staffQuery = """
                            SELECT department, experience_years,
                                   availability, average_rating,
                                   total_reviews
                            FROM staff_profiles
                            WHERE user_id = ?
                            """;

                    try (PreparedStatement staffPS = con.prepareStatement(staffQuery)) {

                        staffPS.setInt(1, userId);

                        try (ResultSet staffRS = staffPS.executeQuery()) {

                            if (staffRS.next()) {

                                return new Staff(
                                        userId,
                                        name,
                                        userEmail,
                                        userPassword,
                                        staffRS.getString("department"),
                                        staffRS.getInt("experience_years"),
                                        staffRS.getString("availability"),
                                        staffRS.getDouble("average_rating"),
                                        staffRS.getInt("total_reviews"));
                            }
                        }
                    }
                }

                ConsoleUI.error(
                        "User profile could not be loaded.");
            }

        } catch (SQLException e) {

            ConsoleUI.error("Login failed: " + e.getMessage());
        }

        return null;
    }

    public boolean displayRooms(int premisesId) {

        String query = """
                SELECT room_id, room_number, room_type, capacity
                FROM rooms
                WHERE premises_id = ?
                ORDER BY room_id
                """;

        List<Room> rooms = new ArrayList<>();

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setInt(1, premisesId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    rooms.add(new Room(
                            rs.getInt("room_id"),
                            rs.getString("room_number"),
                            rs.getString("room_type"),
                            rs.getInt("capacity")));
                }
            }

            displayList(rooms, "AVAILABLE ROOMS", "No rooms registered yet!");
            return !rooms.isEmpty();

        } catch (SQLException e) {

            ConsoleUI.error("Unable to fetch rooms: " + e.getMessage());
            return false;
        }
    }

    // ==================================================
    // 19. FILE READING - ESCALATION RULES CONFIG
    // ==================================================

    public File resolveEscalationConfigFile() {
        String[] candidatePaths = {
                "config" + File.separator + "escalation_rules.txt",
                ".." + File.separator + "config" + File.separator + "escalation_rules.txt",
                "SiteSphere" + File.separator + "config" + File.separator + "escalation_rules.txt"
        };

        for (String path : candidatePaths) {
            File file = new File(path);
            if (file.exists() && file.isFile()) {
                return file;
            }
        }
        return null;
    }

    private Map<String, Integer> createFallbackEscalationRules() {
        Map<String, Integer> fallback = new LinkedHashMap<>();
        fallback.put("Critical", 6);
        fallback.put("High", 24);
        fallback.put("Medium", 72);
        fallback.put("Low", 120);
        return fallback;
    }

    public Map<String, Integer> loadEscalationRules() {
        Map<String, Integer> rules = new LinkedHashMap<>();
        File configFile = resolveEscalationConfigFile();
        List<String> warnings = new ArrayList<>();

        if (configFile == null) {
            ConsoleUI.warning("Configuration file 'config/escalation_rules.txt' not found. "
                    + "Using fallback escalation thresholds.");
            return createFallbackEscalationRules();
        }

        try (BufferedReader reader = new BufferedReader(new FileReader(configFile))) {
            String line;
            int lineNumber = 0;

            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("//")) {
                    continue;
                }

                String[] parts = trimmed.split("=", 2);
                if (parts.length != 2) {
                    warnings.add("Line " + lineNumber + " malformed (expected Priority=Hours): '" + trimmed + "'");
                    continue;
                }

                String rawKey = parts[0].trim();
                String rawVal = parts[1].trim();
                String normalizedKey = normalizePriorityKeyStrict(rawKey);
                if (normalizedKey == null) {
                    warnings.add("Line " + lineNumber + " unknown priority '" + rawKey + "'");
                    continue;
                }

                try {
                    int hours = Integer.parseInt(rawVal);
                    if (hours <= 0) {
                        warnings.add("Line " + lineNumber + " hours must be positive (>0): '" + rawVal + "'");
                        continue;
                    }
                    rules.put(normalizedKey, hours);
                } catch (NumberFormatException ex) {
                    warnings.add("Line " + lineNumber + " invalid integer value for " + normalizedKey + ": '" + rawVal + "'");
                }
            }
        } catch (IOException e) {
            ConsoleUI.warning("Unable to read '" + configFile.getPath() + "' (" + e.getMessage()
                    + "). Using fallback escalation thresholds.");
            return createFallbackEscalationRules();
        }

        if (!warnings.isEmpty()) {
            ConsoleUI.warning("Config warnings in " + configFile.getPath() + ":");
            warnings.forEach(w -> ConsoleUI.warning("  - " + w));
        }

        Map<String, Integer> fallback = createFallbackEscalationRules();
        boolean usedFallbackForMissing = false;
        for (Map.Entry<String, Integer> entry : fallback.entrySet()) {
            if (!rules.containsKey(entry.getKey())) {
                rules.put(entry.getKey(), entry.getValue());
                usedFallbackForMissing = true;
            }
        }

        if (usedFallbackForMissing) {
            ConsoleUI.warning("Some priority thresholds were missing or invalid in config; "
                    + "fallback values applied for missing entries.");
        }

        return rules;
    }

    private String normalizePriorityKeyStrict(String key) {
        if (key == null) return null;
        if (key.equalsIgnoreCase("Low")) return "Low";
        if (key.equalsIgnoreCase("Medium")) return "Medium";
        if (key.equalsIgnoreCase("High")) return "High";
        if (key.equalsIgnoreCase("Critical")) return "Critical";
        return null;
    }

    public void displayEscalationRules() {
        ConsoleUI.printSection("ESCALATION CONFIGURATION");
        File file = resolveEscalationConfigFile();
        ConsoleUI.kv("Config Source", (file != null) ? file.getPath() : "Fallback Defaults (file missing)");
        Map<String, Integer> rules = loadEscalationRules();
        rules.forEach((priority, hours) ->
                ConsoleUI.kv("  " + ConsoleUI.formatPriority(priority), hours + " hour(s) unresolved"));
    }

    // ==================================================
    // 20. AUTOMATIC COMPLAINT ESCALATION
    // ==================================================

    public void displayUnresolvedCriticalComplaints(int premisesId) {
        List<ComplaintRecord> all = fetchComplaints(premisesId);
        List<ComplaintRecord> unresolvedCritical = filterList(
                all,
                c -> !isCompletedStatus(c.status) && isCriticalPriority(c.priority));
        displayList(
                unresolvedCritical,
                "UNRESOLVED CRITICAL COMPLAINTS",
                "No unresolved critical complaints at this time.");
    }

    public int runEscalationCheck(int premisesId) {
        ConsoleUI.printSection("AUTOMATIC ESCALATION ENGINE");
        Map<String, Integer> rules = loadEscalationRules();
        ConsoleUI.info("Active Thresholds (hrs): Critical=" + rules.get("Critical")
                + " | High=" + rules.get("High")
                + " | Medium=" + rules.get("Medium")
                + " | Low=" + rules.get("Low"));

        String selectSql = """
                SELECT c.complaint_id, c.category, c.priority, c.status,
                       c.created_at, c.last_escalated_at,
                       COALESCE(c.escalation_count, 0) AS escalation_count,
                       r.room_number
                FROM complaints c
                JOIN rooms r ON c.room_id = r.room_id
                WHERE c.premises_id = ?
                AND c.status NOT IN ('Resolved', 'Completed')
                FOR UPDATE
                """;

        String updateSql = """
                UPDATE complaints
                SET priority = ?,
                    last_escalated_at = CURRENT_TIMESTAMP,
                    escalation_count = COALESCE(escalation_count, 0) + 1
                WHERE complaint_id = ?
                AND priority = ?
                AND status NOT IN ('Resolved', 'Completed')
                """;

        int scanned = 0;
        int escalatedCount = 0;
        List<String> escalationSummary = new ArrayList<>();

        try (Connection con = Database.getConnection()) {
            con.setAutoCommit(false);

            try {
                try (PreparedStatement ps = con.prepareStatement(selectSql)) {
                    ps.setInt(1, premisesId);

                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            scanned++;
                            int complaintId = rs.getInt("complaint_id");
                            String category = rs.getString("category");
                            String currentPriority = rs.getString("priority");
                            String roomNumber = rs.getString("room_number");
                            Timestamp createdAt = rs.getTimestamp("created_at");
                            Timestamp lastEscalatedAt = rs.getTimestamp("last_escalated_at");

                            if (createdAt == null) {
                                continue;
                            }

                            String normalized = normalizePriority(currentPriority);
                            if ("Critical".equalsIgnoreCase(normalized)) {
                                // Critical remains Critical; do not escalate repeatedly.
                                continue;
                            }

                            Integer thresholdHours = rules.get(normalized);
                            if (thresholdHours == null || thresholdHours <= 0) {
                                continue;
                            }

                            Timestamp referenceTs = (lastEscalatedAt != null) ? lastEscalatedAt : createdAt;
                            double elapsedHours = Math.max(
                                    0.0,
                                    (System.currentTimeMillis() - referenceTs.getTime()) / 3600000.0);

                            if (elapsedHours >= thresholdHours) {
                                String nextPriority = getNextEscalatedPriority(normalized);
                                if (nextPriority.equalsIgnoreCase(normalized)) {
                                    continue;
                                }

                                try (PreparedStatement ups = con.prepareStatement(updateSql)) {
                                    ups.setString(1, nextPriority);
                                    ups.setInt(2, complaintId);
                                    ups.setString(3, currentPriority);

                                    if (ups.executeUpdate() == 1) {
                                        escalatedCount++;
                                        String alertMsg = String.format(
                                                "Escalation Alert: Complaint #%d (%s, Room %s) escalated from %s to %s (unresolved for %.1f hrs; threshold %dh).",
                                                complaintId, category, roomNumber, normalized, nextPriority, elapsedHours, thresholdHours);
                                        notifyAdmins(con, premisesId, alertMsg, "ESCALATION");
                                        escalationSummary.add(String.format(
                                                "  #%-4d | Room %-8s | %-16s | %s -> %s (%.1fh >= %dh)",
                                                complaintId, truncate(roomNumber, 8), truncate(category, 16),
                                                ConsoleUI.formatPriority(normalized),
                                                ConsoleUI.formatPriority(nextPriority),
                                                elapsedHours, thresholdHours));
                                    }
                                }
                            }
                        }
                    }
                }

                con.commit();
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        } catch (SQLException e) {
            ConsoleUI.error("Escalation check failed: " + e.getMessage());
            return 0;
        }

        ConsoleUI.kv("Unresolved Complaints Scanned", String.valueOf(scanned));
        ConsoleUI.kv("Complaints Escalated", String.valueOf(escalatedCount));

        if (escalatedCount > 0) {
            ConsoleUI.printThinSeparator();
            escalationSummary.forEach(System.out::println);
            ConsoleUI.success("Escalation complete. Admin notifications have been dispatched.");
        } else {
            ConsoleUI.info("No complaints exceeded their configured escalation thresholds.");
        }

        return escalatedCount;
    }

    private String getNextEscalatedPriority(String normalizedPriority) {
        if ("Low".equalsIgnoreCase(normalizedPriority)) return "Medium";
        if ("Medium".equalsIgnoreCase(normalizedPriority)) return "High";
        if ("High".equalsIgnoreCase(normalizedPriority)) return "Critical";
        return "Critical";
    }

    // ==================================================
    // 21. ADMIN ANALYTICS DASHBOARD (JAVA STREAMS)
    // ==================================================

    public void displayAnalyticsDashboard(int premisesId) {
        List<ComplaintRecord> complaints = fetchComplaints(premisesId);
        List<StaffCandidate> staffList = fetchStaff(premisesId);

        long totalComplaints = complaints.stream().count();
        long pendingCount = complaints.stream()
                .filter(c -> "Pending".equalsIgnoreCase(c.status))
                .count();
        long assignedCount = complaints.stream()
                .filter(c -> "Assigned".equalsIgnoreCase(c.status))
                .count();
        long inProgressCount = complaints.stream()
                .filter(c -> "In Progress".equalsIgnoreCase(c.status))
                .count();
        long completedCount = complaints.stream()
                .filter(c -> isCompletedStatus(c.status))
                .count();

        List<ComplaintRecord> unresolvedComplaints = complaints.stream()
                .filter(c -> !isCompletedStatus(c.status))
                .collect(Collectors.toList());

        List<ComplaintRecord> criticalComplaints = complaints.stream()
                .filter(c -> isCriticalPriority(c.priority))
                .collect(Collectors.toList());

        long highPriorityCount = complaints.stream()
                .filter(c -> "High".equalsIgnoreCase(c.priority))
                .count();

        Map<String, Long> priorityDist = complaints.stream()
                .collect(Collectors.groupingBy(
                        c -> normalizePriority(c.priority),
                        Collectors.counting()));

        Map<String, Long> statusDist = complaints.stream()
                .collect(Collectors.groupingBy(
                        c -> (c.status != null ? c.status : "Unknown"),
                        Collectors.counting()));

        Optional<Map.Entry<String, Long>> topCategory = complaints.stream()
                .filter(c -> c.category != null && !c.category.isBlank())
                .collect(Collectors.groupingBy(
                        c -> c.category.trim(),
                        Collectors.counting()))
                .entrySet()
                .stream()
                .max(Map.Entry.comparingByValue());

        OptionalDouble avgResolutionHours = complaints.stream()
                .filter(c -> isCompletedStatus(c.status))
                .map(ComplaintRecord::getResolutionHours)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .average();

        List<StaffCandidate> availableStaff = staffList.stream()
                .filter(s -> "Available".equalsIgnoreCase(s.availability))
                .collect(Collectors.toList());

        long busyStaffCount = staffList.stream()
                .filter(s -> "Busy".equalsIgnoreCase(s.availability))
                .count();

        OptionalDouble avgStaffRating = staffList.stream()
                .filter(s -> s.totalReviews > 0)
                .mapToDouble(s -> s.rating)
                .average();

        List<StaffCandidate> highRatedStaff = staffList.stream()
                .filter(s -> s.totalReviews > 0 && s.rating >= 4.0)
                .sorted(Comparator.comparingDouble((StaffCandidate s) -> s.rating).reversed())
                .collect(Collectors.toList());

        ConsoleUI.printBoxHeader("SYSTEM ANALYTICS DASHBOARD", "PREMISES #" + premisesId + " REAL-TIME METRICS", ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "TOTAL COMPLAINTS", totalComplaints), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "PENDING", pendingCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "ASSIGNED", assignedCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "IN PROGRESS", inProgressCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "COMPLETED / RESOLVED", completedCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "UNRESOLVED TOTAL", unresolvedComplaints.size()), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "CRITICAL COMPLAINTS", criticalComplaints.size()), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "HIGH-PRIORITY COMPLAINTS", highPriorityCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxDivider(ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "AVAILABLE STAFF", availableStaff.size()), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "BUSY STAFF", busyStaffCount), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %s", "AVERAGE STAFF RATING",
                avgStaffRating.isPresent() ? String.format("%.2f / 5.00", avgStaffRating.getAsDouble()) : "N/A (no reviews)"),
                ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %d", "HIGH-RATED STAFF (>=4.0)", highRatedStaff.size()), ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %s", "MOST COMMON CATEGORY",
                topCategory.map(e -> e.getKey() + " (" + e.getValue() + ")").orElse("N/A")),
                ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(String.format("  %-28s : %s", "AVG RESOLUTION TIME",
                avgResolutionHours.isPresent() ? String.format("%.2f hours", avgResolutionHours.getAsDouble()) : "N/A (no data)"),
                ConsoleUI.BRIGHT_MAGENTA);

        ConsoleUI.printBoxDivider(ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(ConsoleUI.colorize("  COMPLAINT DISTRIBUTION BY STATUS", ConsoleUI.BRIGHT_CYAN), ConsoleUI.BRIGHT_MAGENTA);
        if (totalComplaints == 0) {
            ConsoleUI.printBoxLine("  No complaints recorded yet.", ConsoleUI.BRIGHT_MAGENTA);
        } else {
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Pending", statusDist.getOrDefault("Pending", 0L), totalComplaints, ConsoleUI.BRIGHT_YELLOW), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Assigned", statusDist.getOrDefault("Assigned", 0L), totalComplaints, ConsoleUI.BRIGHT_BLUE), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("In Progress", statusDist.getOrDefault("In Progress", 0L), totalComplaints, ConsoleUI.BRIGHT_CYAN), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Completed", completedCount, totalComplaints, ConsoleUI.BRIGHT_GREEN), ConsoleUI.BRIGHT_MAGENTA);
        }

        ConsoleUI.printBoxDivider(ConsoleUI.BRIGHT_MAGENTA);
        ConsoleUI.printBoxLine(ConsoleUI.colorize("  COMPLAINT DISTRIBUTION BY PRIORITY", ConsoleUI.BRIGHT_CYAN), ConsoleUI.BRIGHT_MAGENTA);
        if (totalComplaints == 0) {
            ConsoleUI.printBoxLine("  No complaints recorded yet.", ConsoleUI.BRIGHT_MAGENTA);
        } else {
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Critical", priorityDist.getOrDefault("Critical", 0L), totalComplaints, ConsoleUI.BRIGHT_RED), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("High", priorityDist.getOrDefault("High", 0L), totalComplaints, ConsoleUI.BRIGHT_MAGENTA), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Medium", priorityDist.getOrDefault("Medium", 0L), totalComplaints, ConsoleUI.BRIGHT_YELLOW), ConsoleUI.BRIGHT_MAGENTA);
            ConsoleUI.printBoxLine("  " + ConsoleUI.progressBar("Low", priorityDist.getOrDefault("Low", 0L), totalComplaints, ConsoleUI.BRIGHT_GREEN), ConsoleUI.BRIGHT_MAGENTA);
        }
        ConsoleUI.printBoxFooter(ConsoleUI.BRIGHT_MAGENTA);
    }

    public void displayStaffStreamsInsights(int premisesId, String departmentFilter) {
        List<StaffCandidate> staffList = fetchStaff(premisesId);

        if (staffList.isEmpty()) {
            ConsoleUI.warning("No staff members registered for this premises.");
            return;
        }

        if (departmentFilter != null && !departmentFilter.isBlank()) {
            List<StaffCandidate> byDept = staffList.stream()
                    .filter(s -> s.department.equalsIgnoreCase(departmentFilter.trim()))
                    .sorted(Comparator.comparingDouble((StaffCandidate s) -> s.rating).reversed())
                    .collect(Collectors.toList());
            displayList(byDept, "STAFF IN DEPARTMENT: " + departmentFilter.trim().toUpperCase(),
                    "No staff members found in department '" + departmentFilter.trim() + "'.");
            return;
        }

        List<StaffCandidate> available = staffList.stream()
                .filter(s -> "Available".equalsIgnoreCase(s.availability))
                .sorted(Comparator.comparingDouble((StaffCandidate s) -> s.rating).reversed())
                .collect(Collectors.toList());

        List<StaffCandidate> topRated = staffList.stream()
                .filter(s -> s.totalReviews > 0 && s.rating >= 4.0)
                .sorted(Comparator.comparingDouble((StaffCandidate s) -> s.rating).reversed()
                        .thenComparingInt((StaffCandidate s) -> s.experience).reversed())
                .collect(Collectors.toList());

        Map<String, Long> deptCounts = countByKey(staffList, s -> s.department);
        ConsoleUI.printSection("STAFF BY DEPARTMENT (STREAMS)");
        deptCounts.forEach((dept, count) -> ConsoleUI.kv("  " + dept, count + " staff"));

        displayList(available, "AVAILABLE STAFF (STREAM SORTED BY RATING)", "No staff currently available.");
        displayList(topRated, "HIGH-RATED STAFF (>= 4.0 STARS)", "No staff with rating >= 4.0 yet.");
    }

    // ==================================================
    // 22. NOTIFICATION SYSTEM
    // ==================================================

    private void createNotification(Connection con, int userId, String message, String type)
            throws SQLException {
        String sql = """
                INSERT INTO notifications (user_id, message, notification_type, is_read)
                VALUES (?, ?, ?, FALSE)
                """;
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, message);
            ps.setString(3, type);
            ps.executeUpdate();
        }
    }

    private void notifyAdmins(Connection con, int premisesId, String message, String type)
            throws SQLException {
        String findAdmins = """
                SELECT user_id
                FROM users
                WHERE premises_id = ?
                AND role = 'Admin'
                """;
        try (PreparedStatement ps = con.prepareStatement(findAdmins)) {
            ps.setInt(1, premisesId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    createNotification(con, rs.getInt("user_id"), message, type);
                }
            }
        }
    }

    public int getUnreadNotificationCount(int userId) {
        String sql = """
                SELECT COUNT(*)
                FROM notifications
                WHERE user_id = ?
                AND is_read = FALSE
                """;
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            ConsoleUI.error("Unable to count notifications: " + e.getMessage());
        }
        return 0;
    }

    public List<NotificationItem> fetchNotifications(int userId, boolean unreadOnly) {
        List<NotificationItem> list = new ArrayList<>();
        String sql = unreadOnly
                ? """
                  SELECT notification_id, user_id, message, notification_type, is_read, created_at
                  FROM notifications
                  WHERE user_id = ? AND is_read = FALSE
                  ORDER BY created_at DESC, notification_id DESC
                  """
                : """
                  SELECT notification_id, user_id, message, notification_type, is_read, created_at
                  FROM notifications
                  WHERE user_id = ?
                  ORDER BY is_read ASC, created_at DESC, notification_id DESC
                  """;

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new NotificationItem(
                            rs.getInt("notification_id"),
                            rs.getInt("user_id"),
                            rs.getString("message"),
                            rs.getString("notification_type"),
                            rs.getBoolean("is_read"),
                            rs.getTimestamp("created_at")));
                }
            }
        } catch (SQLException e) {
            ConsoleUI.error("Unable to fetch notifications: " + e.getMessage());
        }
        return list;
    }

    public void displayNotifications(int userId, boolean unreadOnly) {
        List<NotificationItem> notifications = fetchNotifications(userId, unreadOnly);
        String title = unreadOnly ? "UNREAD NOTIFICATIONS" : "ALL NOTIFICATIONS";
        String emptyMsg = unreadOnly
                ? "You have no unread notifications."
                : "No notifications found.";
        displayList(notifications, title, emptyMsg);
    }

    public boolean markNotificationAsRead(int notificationId, int userId) {
        String sql = """
                UPDATE notifications
                SET is_read = TRUE
                WHERE notification_id = ?
                AND user_id = ?
                """;
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, notificationId);
            ps.setInt(2, userId);
            if (ps.executeUpdate() > 0) {
                ConsoleUI.success("Notification #" + notificationId + " marked as read.");
                return true;
            }
            ConsoleUI.warning("Notification not found or does not belong to your account.");
        } catch (SQLException e) {
            ConsoleUI.error("Failed to update notification: " + e.getMessage());
        }
        return false;
    }

    public int markAllNotificationsAsRead(int userId) {
        String sql = """
                UPDATE notifications
                SET is_read = TRUE
                WHERE user_id = ?
                AND is_read = FALSE
                """;
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            int updated = ps.executeUpdate();
            if (updated > 0) {
                ConsoleUI.success(updated + " notification(s) marked as read.");
            } else {
                ConsoleUI.info("All notifications are already marked as read.");
            }
            return updated;
        } catch (SQLException e) {
            ConsoleUI.error("Failed to mark notifications as read: " + e.getMessage());
        }
        return 0;
    }

}