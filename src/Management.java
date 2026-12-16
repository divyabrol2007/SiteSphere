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
// management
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
            System.out.println("[INFO] Assignment running through Thread: "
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
            System.out.println("[INFO] Assignment running through Runnable: "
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
                    availability,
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
                    priority,
                    status,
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
            String readBadge = isRead ? "[READ]  " : "[UNREAD]";
            String typeBadge = "[" + (notificationType != null && !notificationType.isBlank()
                    ? notificationType.toUpperCase() : "NOTICE") + "]";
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

    static class ActionResult {
        final boolean ok;
        final String message;

        ActionResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    static class OccupantRegistrationResult {
        final boolean ok;
        final int occupantId;
        final int roomId;
        final String roomNumber;
        final String message;

        OccupantRegistrationResult(boolean ok, int occupantId, int roomId, String roomNumber, String message) {
            this.ok = ok;
            this.occupantId = occupantId;
            this.roomId = roomId;
            this.roomNumber = roomNumber;
            this.message = message;
        }
    }

    static class PremisesInfo {
        final int premisesId;
        final String name;
        final String address;
        final String category;

        PremisesInfo(int premisesId, String name, String address, String category) {
            this.premisesId = premisesId;
            this.name = name;
            this.address = address;
            this.category = category;
        }
    }

    static class EscalationResult {
        final int scanned;
        final int escalated;
        final List<String> details;

        EscalationResult(int scanned, int escalated, List<String> details) {
            this.scanned = scanned;
            this.escalated = escalated;
            this.details = details;
        }
    }

    static class AnalyticsSummary {
        final long totalComplaints;
        final long pendingCount;
        final long assignedCount;
        final long inProgressCount;
        final long completedCount;
        final long unresolvedCount;
        final long criticalCount;
        final long highPriorityCount;
        final long availableStaffCount;
        final long busyStaffCount;
        final Double avgStaffRating;
        final long highRatedStaffCount;
        final String topCategoryName;
        final long topCategoryCount;
        final Double avgResolutionHours;
        final Map<String, Long> priorityDist;
        final Map<String, Long> statusDist;

        AnalyticsSummary(
                long totalComplaints, long pendingCount, long assignedCount,
                long inProgressCount, long completedCount, long unresolvedCount,
                long criticalCount, long highPriorityCount, long availableStaffCount,
                long busyStaffCount, Double avgStaffRating, long highRatedStaffCount,
                String topCategoryName, long topCategoryCount, Double avgResolutionHours,
                Map<String, Long> priorityDist, Map<String, Long> statusDist) {
            this.totalComplaints = totalComplaints;
            this.pendingCount = pendingCount;
            this.assignedCount = assignedCount;
            this.inProgressCount = inProgressCount;
            this.completedCount = completedCount;
            this.unresolvedCount = unresolvedCount;
            this.criticalCount = criticalCount;
            this.highPriorityCount = highPriorityCount;
            this.availableStaffCount = availableStaffCount;
            this.busyStaffCount = busyStaffCount;
            this.avgStaffRating = avgStaffRating;
            this.highRatedStaffCount = highRatedStaffCount;
            this.topCategoryName = topCategoryName;
            this.topCategoryCount = topCategoryCount;
            this.avgResolutionHours = avgResolutionHours;
            this.priorityDist = priorityDist;
            this.statusDist = statusDist;
        }
    }

    // ==================================================
    // GENERIC REUSABLE UTILITIES (JAVA GENERICS)
    // ==================================================

    public <T> void displayList(List<T> list) {
        if (list == null || list.isEmpty()) {
            System.out.println("[WARN] No records found to display.");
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
                System.out.println("  ------------------------------------------------------------");
            }
        }
    }

    public <T extends Displayable> void displayList(
            List<T> list, String sectionTitle, String emptyMessage) {
        System.out.println("\n--- " + sectionTitle + " ---");
        if (list == null || list.isEmpty()) {
            System.out.println("[WARN] " + emptyMessage);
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

    static boolean isCompletedStatus(String status) {
        return status != null
                && (status.equalsIgnoreCase("Resolved")
                    || status.equalsIgnoreCase("Completed"));
    }

    static boolean isCriticalPriority(String priority) {
        return priority != null
                && (priority.equalsIgnoreCase("Critical")
                    || priority.equalsIgnoreCase("Emergency"));
    }

    static String normalizePriority(String priority) {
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
            System.err.println("[ERR] Category and description cannot be empty.");
            return -1;
        }

        String normalizedPriority = normalizePriority(priority);

        // Step 1: Validate room and occupant (room must belong to premises and either be unassigned or belong to this occupant)
        String checkQuery = """
                SELECT r.room_number, u.name AS occupant_name
                FROM rooms r
                JOIN users u
                    ON u.user_id = ?
                    AND u.premises_id = r.premises_id
                    AND u.role = 'Occupant'
                WHERE r.room_id = ?
                AND r.premises_id = ?
                AND (r.occupant_id IS NULL OR r.occupant_id = u.user_id)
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
                            System.err.println(
                                    "[ERR] Invalid Room ID or room does not belong to your premises!");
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

                    System.out.println("[OK] Complaint registered successfully! Complaint ID: #" + complaintId);
                    return complaintId;
                }

                con.rollback();

            } catch (SQLException e) {
                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            System.err.println("[ERR] Complaint registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 2. FETCH & DISPLAY COMPLAINTS
    // ==================================================

    List<ComplaintRecord> fetchComplaints(int premisesId) {
        return fetchComplaintsFiltered(premisesId, null, null);
    }

    List<ComplaintRecord> fetchComplaintsFiltered(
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
            System.err.println("[ERR] Unable to fetch complaints: " + e.getMessage());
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

    ArrayList<StaffCandidate> fetchStaff(int premisesId) {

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
            System.err.println("[ERR] Unable to fetch staff profiles: " + e.getMessage());
        }

        return staffList;
    }

    // ==================================================
    // 4. RECOMMEND STAFF
    // ==================================================

    ArrayList<StaffCandidate> getRecommendedStaff(int premisesId) {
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

        return staffList;
    }

    public void recommendStaff(int premisesId) {

        ArrayList<StaffCandidate> staffList = getRecommendedStaff(premisesId);

        System.out.println("\n--- STAFF RECOMMENDATIONS ---");

        boolean found = false;

        for (StaffCandidate staff : staffList) {

            if (staff.getScore() >= 0) {

                staff.display();

                System.out.printf(
                        "  Recommendation Score: %.2f%n",
                        staff.getScore());
                System.out.println("  ------------------------------------------------------------");

                found = true;
            }
        }

        if (!found) {
            System.out.println("[WARN] No available staff members found.");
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
                                System.err.println("[ERR] Complaint not found.");
                                con.rollback();
                                return false;
                            }

                            premisesId = rs.getInt("premises_id");
                            if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                                System.err.println("[ERR] Unauthorized: Complaint does not belong to your premises.");
                                con.rollback();
                                return false;
                            }

                            if (!rs.getString("status")
                                    .equalsIgnoreCase("Pending")) {

                                System.out.println("[WARN] Complaint is not pending.");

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

                                System.out.println(
                                        "[OK] Staff assigned successfully! Assigned Staff: " + staff.name);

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

                    System.out.println(
                            "[WARN] No available staff member could be assigned.");

                    return false;

                } catch (SQLException e) {

                    con.rollback();
                    throw e;
                }

            } catch (SQLException e) {

                System.err.println("[ERR] Staff assignment failed: " + e.getMessage());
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
            System.err.println("[ERR] Thread execution interrupted.");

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
            System.err.println("[ERR] Thread execution interrupted.");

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
        ActionResult res = startComplaintResult(complaintId, staffId, expectedPremisesId);
        System.out.println((res.ok ? "[OK] " : "[ERR] ") + res.message);
    }

    ActionResult startComplaintResult(int complaintId, int staffId, int expectedPremisesId) {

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
                            con.rollback();
                            return new ActionResult(false, "Complaint not found.");
                        }

                        int premisesId = rs.getInt("premises_id");
                        Integer assignedStaff = (rs.getObject("assigned_staff_id") != null)
                                ? rs.getInt("assigned_staff_id") : null;
                        String status = rs.getString("status");

                        if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                            con.rollback();
                            return new ActionResult(false, "Unauthorized: Complaint belongs to a different premises.");
                        }

                        if (staffId > 0 && (assignedStaff == null || assignedStaff != staffId)) {
                            con.rollback();
                            return new ActionResult(false, "Unauthorized: You can only start complaints assigned to you.");
                        }

                        if (!"Assigned".equalsIgnoreCase(status)) {
                            con.rollback();
                            return new ActionResult(false, "Complaint cannot be started (current status: " + status + ").");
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
                        return new ActionResult(true, "Maintenance work started.");
                    } else {
                        con.rollback();
                        return new ActionResult(false, "Complaint cannot be started.");
                    }
                }

            } catch (SQLException e) {
                con.rollback();
                throw e;
            }

        } catch (SQLException e) {
            return new ActionResult(false, "Failed to start complaint: " + e.getMessage());
        }
    }

    // ==================================================
    // 7. COMPLETE COMPLAINT
    // ==================================================

    public void completeComplaint(int complaintId) {
        completeComplaint(complaintId, -1, -1);
    }

    public void completeComplaint(int complaintId, int expectedStaffId, int expectedPremisesId) {
        ActionResult res = completeComplaintResult(complaintId, expectedStaffId, expectedPremisesId);
        System.out.println((res.ok ? "[OK] " : "[ERR] ") + res.message);
    }

    ActionResult completeComplaintResult(int complaintId, int expectedStaffId, int expectedPremisesId) {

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

                            con.rollback();
                            return new ActionResult(false, "Complaint or assigned staff not found.");
                        }

                        int premisesId = rs.getInt("premises_id");
                        staffId = rs.getInt("assigned_staff_id");
                        occupantId = rs.getInt("occupant_id");
                        category = rs.getString("category");

                        if (expectedPremisesId > 0 && premisesId != expectedPremisesId) {
                            con.rollback();
                            return new ActionResult(false, "Unauthorized: Complaint belongs to a different premises.");
                        }

                        if (expectedStaffId > 0 && staffId != expectedStaffId) {
                            con.rollback();
                            return new ActionResult(false, "Unauthorized: You can only complete complaints assigned to you.");
                        }
                    }
                }

                try (PreparedStatement ps = con.prepareStatement(query)) {

                    ps.setInt(1, complaintId);

                    if (ps.executeUpdate() == 0) {

                        con.rollback();
                        return new ActionResult(false, "Complaint must be in progress first.");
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

                return new ActionResult(true, "Complaint resolved successfully!");

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {
            return new ActionResult(false, "Failed to complete complaint: " + e.getMessage());
        }
    }

    // ==================================================
    // 8. ADD REVIEW
    // ==================================================

    public void addReview(int complaintId, int occupantId,
            double rating, String reviewText) {
        ActionResult res = addReviewResult(complaintId, occupantId, rating, reviewText);
        System.out.println((res.ok ? "[OK] " : "[ERR] ") + res.message);
    }

    ActionResult addReviewResult(int complaintId, int occupantId,
            double rating, String reviewText) {

        if (rating < 1 || rating > 5) {
            return new ActionResult(false, "Rating must be between 1 and 5.");
        }

        if (reviewText == null || reviewText.isBlank()) {
            return new ActionResult(false, "Review text cannot be empty.");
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

                            con.rollback();
                            return new ActionResult(false,
                                    "Review not allowed for this complaint (must be yours and Resolved).");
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

                return new ActionResult(true, "Review submitted successfully!");

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            return new ActionResult(false,
                    "Review submission failed. A review may already exist for this complaint.");
        }
    }

    // ==================================================
    // 9. ADD OPTIONAL TIP
    // ==================================================

    public void addTip(int complaintId, int occupantId, double amount) {
        ActionResult res = addTipResult(complaintId, occupantId, amount);
        System.out.println((res.ok ? "[OK] " : "[ERR] ") + res.message);
    }

    ActionResult addTipResult(int complaintId, int occupantId, double amount) {

        if (amount <= 0) {
            return new ActionResult(false, "Tip amount must be positive.");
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
                return new ActionResult(true, "Tip recorded successfully!");
            } else {
                return new ActionResult(false,
                        "Tip cannot be recorded for this complaint (must be yours and Resolved).");
            }

        } catch (SQLException e) {
            return new ActionResult(false, "Failed to record tip: " + e.getMessage());
        }
    }

    // ==================================================
    // 10. BUBBLE SORT - RATING
    // ==================================================

    ArrayList<StaffCandidate> getStaffSortedByRating(int premisesId) {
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
        return list;
    }

    public void sortStaffByRating(int premisesId) {
        ArrayList<StaffCandidate> list = getStaffSortedByRating(premisesId);
        displayList(list, "STAFF SORTED BY RATING (BUBBLE SORT)", "No staff members registered.");
    }

    // ==================================================
    // 11. SELECTION SORT - WORKLOAD
    // ==================================================

    ArrayList<StaffCandidate> getStaffSortedByWorkload(int premisesId) {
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
        return list;
    }

    public void sortStaffByWorkload(int premisesId) {
        ArrayList<StaffCandidate> list = getStaffSortedByWorkload(premisesId);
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

    ArrayList<StaffCandidate> getStaffSortedByAvailability(int premisesId) {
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
        return list;
    }

    public void sortStaffByAvailability(int premisesId) {
        ArrayList<StaffCandidate> list = getStaffSortedByAvailability(premisesId);
        displayList(list, "STAFF SORTED BY AVAILABILITY (INSERTION SORT)", "No staff members registered.");
    }

    // ==================================================
    // 13. MERGE SORT - EXPERIENCE
    // ==================================================

    ArrayList<StaffCandidate> getStaffSortedByExperience(int premisesId) {
        ArrayList<StaffCandidate> list = fetchStaff(premisesId);
        mergeSort(list, 0, list.size() - 1);
        return list;
    }

    public void sortStaffByExperience(int premisesId) {
        ArrayList<StaffCandidate> list = getStaffSortedByExperience(premisesId);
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
            System.err.println("[ERR] Premises name and address cannot be empty.");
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

                    System.out.println(
                            "[OK] Premises registered successfully! Premises ID: " + premisesId);

                    return premisesId;
                }
            }

        } catch (SQLException e) {

            System.err.println("[ERR] Premises registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 15. REGISTER ADMIN OR OCCUPANT
    // ==================================================

    public static final int SINGLE_SEAT_CAPACITY = 1;
    public static final String EMAIL_REGEX = "^[A-Za-z]+[0-9]+@gmail\\.com$";
    public static final String EMAIL_RULE_MSG =
            "Invalid email! Format must be text followed by numbers and @gmail.com (e.g. hitesh29@gmail.com).";

    public static boolean isValidEmail(String email) {
        return email != null && email.trim().matches(EMAIL_REGEX);
    }

    public int registerUser(int premisesId, String name,
            String email, String password,
            String role) {

        if ("Occupant".equalsIgnoreCase(role)) {
            System.err.println("[ERR] Occupant registration requires registering a room. Use registerOccupantWithRoom().");
            return -1;
        }

        if (!role.equalsIgnoreCase("Admin")) {
            System.err.println("[ERR] Invalid user role.");
            return -1;
        }

        if (name == null || name.isBlank()
                || email == null || email.isBlank()
                || password == null || password.isBlank()) {
            System.err.println("[ERR] Name, email, and password are required.");
            return -1;
        }

        if (!isValidEmail(email)) {
            System.err.println("[ERR] " + EMAIL_RULE_MSG);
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

                    System.out.println(
                            "[OK] " + role + " registered successfully! User ID: " + userId);

                    return userId;
                }
            }

        } catch (SQLException e) {

            System.err.println("[ERR] User registration failed: " + e.getMessage());
        }

        return -1;
    }

    public OccupantRegistrationResult registerOccupantWithRoom(
            int premisesId,
            String name,
            String email,
            String password,
            String roomNumber) {

        if (name == null || name.isBlank()
                || email == null || email.isBlank()
                || password == null || password.isBlank()
                || roomNumber == null || roomNumber.isBlank()) {
            String msg = "Occupant name, email, password, and an existing room number are required.";
            System.err.println("[ERR] " + msg);
            return new OccupantRegistrationResult(false, -1, -1, "", msg);
        }

        if (!isValidEmail(email)) {
            System.err.println("[ERR] " + EMAIL_RULE_MSG);
            return new OccupantRegistrationResult(false, -1, -1, "", EMAIL_RULE_MSG);
        }

        String cleanName = name.trim();
        String cleanEmail = email.trim();
        String cleanRoomNumber = roomNumber.trim();

        String checkRoomSql = """
                SELECT room_id, room_number, occupant_id
                FROM rooms
                WHERE premises_id = ? AND LOWER(room_number) = LOWER(?)
                FOR UPDATE
                """;
        String checkEmailSql = """
                SELECT user_id
                FROM users
                WHERE premises_id = ? AND LOWER(email) = LOWER(?)
                """;
        String insertUserSql = """
                INSERT INTO users (premises_id, name, email, password, role)
                VALUES (?, ?, ?, ?, 'Occupant')
                """;
        String claimRoomSql = """
                UPDATE rooms
                SET capacity = ?, occupant_id = ?
                WHERE room_id = ?
                """;

        try (Connection con = Database.getConnection()) {
            con.setAutoCommit(false);
            try {
                Integer existingRoomId = null;
                String canonicalRoomNumber = cleanRoomNumber;
                Integer existingOccupantId = null;

                try (PreparedStatement ps = con.prepareStatement(checkRoomSql)) {
                    ps.setInt(1, premisesId);
                    ps.setString(2, cleanRoomNumber);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            existingRoomId = rs.getInt("room_id");
                            canonicalRoomNumber = rs.getString("room_number");
                            int occ = rs.getInt("occupant_id");
                            if (!rs.wasNull() && occ > 0) {
                                existingOccupantId = occ;
                            }
                        }
                    }
                }

                if (existingRoomId == null) {
                    con.rollback();
                    String msg = "Room " + cleanRoomNumber
                            + " does not exist in this premises. Please add the room first!";
                    System.err.println("[ERR] " + msg);
                    return new OccupantRegistrationResult(false, -1, -1, cleanRoomNumber, msg);
                }

                if (existingOccupantId != null) {
                    con.rollback();
                    String msg = "Room " + canonicalRoomNumber
                            + " is already occupied! All rooms have single-seat capacity (1).";
                    System.err.println("[ERR] " + msg);
                    return new OccupantRegistrationResult(false, -1, -1, canonicalRoomNumber, msg);
                }

                try (PreparedStatement ps = con.prepareStatement(checkEmailSql)) {
                    ps.setInt(1, premisesId);
                    ps.setString(2, cleanEmail);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            con.rollback();
                            String msg = "Occupant registration failed: email already exists in this premises.";
                            System.err.println("[ERR] " + msg);
                            return new OccupantRegistrationResult(false, -1, -1, canonicalRoomNumber, msg);
                        }
                    }
                }

                int occupantId = -1;
                try (PreparedStatement ps = con.prepareStatement(insertUserSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, premisesId);
                    ps.setString(2, cleanName);
                    ps.setString(3, cleanEmail);
                    ps.setString(4, password);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        if (rs.next()) {
                            occupantId = rs.getInt(1);
                        }
                    }
                }

                if (occupantId <= 0) {
                    con.rollback();
                    return new OccupantRegistrationResult(false, -1, -1, canonicalRoomNumber,
                            "Failed to create occupant record.");
                }

                try (PreparedStatement ps = con.prepareStatement(claimRoomSql)) {
                    ps.setInt(1, SINGLE_SEAT_CAPACITY);
                    ps.setInt(2, occupantId);
                    ps.setInt(3, existingRoomId);
                    if (ps.executeUpdate() != 1) {
                        con.rollback();
                        return new OccupantRegistrationResult(false, -1, -1, canonicalRoomNumber,
                                "Failed to assign room to occupant.");
                    }
                }

                con.commit();
                String okMsg = "Occupant registered (ID: " + occupantId + ") and assigned to Room "
                        + canonicalRoomNumber + " (Single Seat)!";
                System.out.println("[OK] " + okMsg);
                return new OccupantRegistrationResult(true, occupantId, existingRoomId, canonicalRoomNumber, okMsg);
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("[ERR] Occupant & room registration failed: " + e.getMessage());
            return new OccupantRegistrationResult(false, -1, -1, cleanRoomNumber,
                    "Registration failed: " + e.getMessage());
        }
    }

    // ==================================================
    // 16. ADD ROOM
    // ==================================================

    public boolean addRoom(int premisesId, String roomNumber, String roomType) {
        return addRoom(premisesId, roomNumber, roomType, SINGLE_SEAT_CAPACITY);
    }

    public boolean addRoom(int premisesId, String roomNumber,
            String roomType, int capacity) {

        if (roomNumber == null || roomNumber.isBlank()
                || roomType == null || roomType.isBlank()) {
            System.err.println("[ERR] Room number and room type are required.");
            return false;
        }

        if (capacity != SINGLE_SEAT_CAPACITY) {

            System.err.println("[ERR] All rooms currently have single-seat capacity (capacity must be 1).");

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
            ps.setInt(4, SINGLE_SEAT_CAPACITY);

            ps.executeUpdate();

            System.out.println("[OK] Room added successfully (Capacity: 1 - Single Seat)!");

            return true;

        } catch (SQLException e) {

            System.err.println("[ERR] Room could not be added: " + e.getMessage());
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
            System.err.println("[ERR] All staff registration fields are required.");
            return -1;
        }

        if (!isValidEmail(email)) {
            System.err.println("[ERR] " + EMAIL_RULE_MSG);
            return -1;
        }

        if (experience < 0) {

            System.err.println("[ERR] Experience cannot be negative.");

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

                System.out.println("[OK] Staff registered successfully! Staff ID: " + staffId);

                return staffId;

            } catch (SQLException e) {

                con.rollback();
                throw e;
            }

        } catch (SQLException e) {

            System.err.println("[ERR] Staff registration failed: " + e.getMessage());
        }

        return -1;
    }

    // ==================================================
    // 18. LOGIN USER
    // ==================================================

    public User loginUser(String email, String password,
            int premisesId) {

        if (email == null || email.isBlank() || password == null) {
            System.err.println("[ERR] Email and password are required.");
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

                    System.err.println("[ERR] Invalid login details.");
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

                System.err.println("[ERR] User profile could not be loaded.");
            }

        } catch (SQLException e) {

            System.err.println("[ERR] Login failed: " + e.getMessage());
        }

        return null;
    }

    List<PremisesInfo> fetchPremisesList() {
        List<PremisesInfo> list = new ArrayList<>();
        String sql = "SELECT premises_id, premises_name, address, category FROM premises ORDER BY premises_id";
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new PremisesInfo(
                        rs.getInt("premises_id"),
                        rs.getString("premises_name"),
                        rs.getString("address"),
                        rs.getString("category")));
            }
        } catch (SQLException e) {
            System.err.println("[ERR] Unable to fetch premises: " + e.getMessage());
        }
        return list;
    }

    Set<Integer> fetchReviewedComplaintIds(int occupantId) {
        Set<Integer> ids = new HashSet<>();
        String sql = "SELECT complaint_id FROM reviews WHERE occupant_id = ?";
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, occupantId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt("complaint_id"));
                }
            }
        } catch (SQLException e) {
            System.err.println("[ERR] Unable to fetch reviewed complaints: " + e.getMessage());
        }
        return ids;
    }

    List<Room> fetchRooms(int premisesId) {
        String query = """
                SELECT r.room_id, r.room_number, r.room_type, r.capacity,
                       r.occupant_id, u.name AS occupant_name
                FROM rooms r
                LEFT JOIN users u ON r.occupant_id = u.user_id
                WHERE r.premises_id = ?
                ORDER BY r.room_id
                """;

        List<Room> rooms = new ArrayList<>();

        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {

            ps.setInt(1, premisesId);

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    int occIdVal = rs.getInt("occupant_id");
                    Integer occId = rs.wasNull() ? null : occIdVal;
                    rooms.add(new Room(
                            rs.getInt("room_id"),
                            rs.getString("room_number"),
                            rs.getString("room_type"),
                            rs.getInt("capacity"),
                            occId,
                            rs.getString("occupant_name")));
                }
            }
        } catch (SQLException e) {
            System.err.println("[ERR] Unable to fetch rooms: " + e.getMessage());
        }
        return rooms;
    }

    List<Room> fetchRoomsForOccupant(int premisesId, int occupantId) {
        String query = """
                SELECT r.room_id, r.room_number, r.room_type, r.capacity,
                       r.occupant_id, u.name AS occupant_name
                FROM rooms r
                LEFT JOIN users u ON r.occupant_id = u.user_id
                WHERE r.premises_id = ? AND r.occupant_id = ?
                ORDER BY r.room_id
                """;

        List<Room> rooms = new ArrayList<>();
        try (Connection con = Database.getConnection();
                PreparedStatement ps = con.prepareStatement(query)) {
            ps.setInt(1, premisesId);
            ps.setInt(2, occupantId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int occIdVal = rs.getInt("occupant_id");
                    Integer occId = rs.wasNull() ? null : occIdVal;
                    rooms.add(new Room(
                            rs.getInt("room_id"),
                            rs.getString("room_number"),
                            rs.getString("room_type"),
                            rs.getInt("capacity"),
                            occId,
                            rs.getString("occupant_name")));
                }
            }
        } catch (SQLException e) {
            System.err.println("[ERR] Unable to fetch occupant room: " + e.getMessage());
        }

        if (rooms.isEmpty()) {
            return fetchRooms(premisesId);
        }
        return rooms;
    }

    public boolean displayRooms(int premisesId) {
        List<Room> rooms = fetchRooms(premisesId);
        displayList(rooms, "AVAILABLE ROOMS", "No rooms registered yet!");
        return !rooms.isEmpty();
    }

    public boolean displayRoomsForOccupant(int premisesId, int occupantId) {
        List<Room> rooms = fetchRoomsForOccupant(premisesId, occupantId);
        displayList(rooms, "YOUR REGISTERED ROOM", "No rooms registered yet!");
        return !rooms.isEmpty();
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
            System.out.println("[WARN] Configuration file 'config/escalation_rules.txt' not found. "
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
            System.out.println("[WARN] Unable to read '" + configFile.getPath() + "' (" + e.getMessage()
                    + "). Using fallback escalation thresholds.");
            return createFallbackEscalationRules();
        }

        if (!warnings.isEmpty()) {
            System.out.println("[WARN] Config warnings in " + configFile.getPath() + ":");
            warnings.forEach(w -> System.out.println("[WARN]   - " + w));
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
            System.out.println("[WARN] Some priority thresholds were missing or invalid in config; "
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
        System.out.println("\n--- ESCALATION CONFIGURATION ---");
        File file = resolveEscalationConfigFile();
        System.out.println("  Config Source : " + ((file != null) ? file.getPath() : "Fallback Defaults (file missing)"));
        Map<String, Integer> rules = loadEscalationRules();
        rules.forEach((priority, hours) ->
                System.out.println("  " + priority + " : " + hours + " hour(s) unresolved"));
    }

    // ==================================================
    // 20. AUTOMATIC COMPLAINT ESCALATION
    // ==================================================

    List<ComplaintRecord> getUnresolvedCriticalComplaints(int premisesId) {
        List<ComplaintRecord> all = fetchComplaints(premisesId);
        return filterList(
                all,
                c -> !isCompletedStatus(c.status) && isCriticalPriority(c.priority));
    }

    public void displayUnresolvedCriticalComplaints(int premisesId) {
        List<ComplaintRecord> unresolvedCritical = getUnresolvedCriticalComplaints(premisesId);
        displayList(
                unresolvedCritical,
                "UNRESOLVED CRITICAL COMPLAINTS",
                "No unresolved critical complaints at this time.");
    }

    public int runEscalationCheck(int premisesId) {
        System.out.println("\n--- AUTOMATIC ESCALATION ENGINE ---");
        Map<String, Integer> rules = loadEscalationRules();
        System.out.println("[INFO] Active Thresholds (hrs): Critical=" + rules.get("Critical")
                + " | High=" + rules.get("High")
                + " | Medium=" + rules.get("Medium")
                + " | Low=" + rules.get("Low"));

        EscalationResult result = runEscalationCheckWithResult(premisesId);

        System.out.println("  Unresolved Complaints Scanned : " + result.scanned);
        System.out.println("  Complaints Escalated          : " + result.escalated);

        if (result.escalated > 0) {
            System.out.println("  ------------------------------------------------------------");
            result.details.forEach(d -> System.out.println("  " + d));
            System.out.println("[OK] Escalation complete. Admin notifications have been dispatched.");
        } else {
            System.out.println("[INFO] No complaints exceeded their configured escalation thresholds.");
        }

        return result.escalated;
    }

    EscalationResult runEscalationCheckWithResult(int premisesId) {
        Map<String, Integer> rules = loadEscalationRules();
        return runEscalationCheckInternal(premisesId, rules);
    }

    private EscalationResult runEscalationCheckInternal(
            int premisesId, Map<String, Integer> rules) {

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
                                                "Complaint #%d (Room %s, %s): %s -> %s (%.1fh >= %dh)",
                                                complaintId, roomNumber, category, normalized, nextPriority,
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
            System.err.println("[ERR] Escalation check failed: " + e.getMessage());
            return new EscalationResult(0, 0, List.of("Escalation check failed: " + e.getMessage()));
        }

        return new EscalationResult(scanned, escalatedCount, escalationSummary);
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

    AnalyticsSummary computeAnalytics(int premisesId) {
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

        long unresolvedCount = complaints.stream()
                .filter(c -> !isCompletedStatus(c.status))
                .count();

        long criticalCount = complaints.stream()
                .filter(c -> isCriticalPriority(c.priority))
                .count();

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

        long availableStaffCount = staffList.stream()
                .filter(s -> "Available".equalsIgnoreCase(s.availability))
                .count();

        long busyStaffCount = staffList.stream()
                .filter(s -> "Busy".equalsIgnoreCase(s.availability))
                .count();

        OptionalDouble avgStaffRating = staffList.stream()
                .filter(s -> s.totalReviews > 0)
                .mapToDouble(s -> s.rating)
                .average();

        long highRatedStaffCount = staffList.stream()
                .filter(s -> s.totalReviews > 0 && s.rating >= 4.0)
                .count();

        return new AnalyticsSummary(
                totalComplaints,
                pendingCount,
                assignedCount,
                inProgressCount,
                completedCount,
                unresolvedCount,
                criticalCount,
                highPriorityCount,
                availableStaffCount,
                busyStaffCount,
                avgStaffRating.isPresent() ? avgStaffRating.getAsDouble() : null,
                highRatedStaffCount,
                topCategory.map(Map.Entry::getKey).orElse(null),
                topCategory.map(Map.Entry::getValue).orElse(0L),
                avgResolutionHours.isPresent() ? avgResolutionHours.getAsDouble() : null,
                priorityDist,
                statusDist);
    }

    public void displayAnalyticsDashboard(int premisesId) {
        AnalyticsSummary s = computeAnalytics(premisesId);

        System.out.println("\n=== SYSTEM ANALYTICS DASHBOARD (Premises #" + premisesId + ") ===");
        System.out.printf("  %-26s : %d%n", "Total Complaints", s.totalComplaints);
        System.out.printf("  %-26s : %d%n", "Pending", s.pendingCount);
        System.out.printf("  %-26s : %d%n", "Assigned", s.assignedCount);
        System.out.printf("  %-26s : %d%n", "In Progress", s.inProgressCount);
        System.out.printf("  %-26s : %d%n", "Completed / Resolved", s.completedCount);
        System.out.printf("  %-26s : %d%n", "Unresolved Total", s.unresolvedCount);
        System.out.printf("  %-26s : %d%n", "Critical Complaints", s.criticalCount);
        System.out.printf("  %-26s : %d%n", "High-Priority Complaints", s.highPriorityCount);
        System.out.printf("  %-26s : %d%n", "Available Staff", s.availableStaffCount);
        System.out.printf("  %-26s : %d%n", "Busy Staff", s.busyStaffCount);
        System.out.printf("  %-26s : %s%n", "Average Staff Rating",
                s.avgStaffRating != null ? String.format("%.2f / 5.00", s.avgStaffRating) : "N/A (no reviews)");
        System.out.printf("  %-26s : %d%n", "High-Rated Staff (>=4.0)", s.highRatedStaffCount);
        System.out.printf("  %-26s : %s%n", "Most Common Category",
                s.topCategoryName != null ? (s.topCategoryName + " (" + s.topCategoryCount + ")") : "N/A");
        System.out.printf("  %-26s : %s%n", "Avg Resolution Time",
                s.avgResolutionHours != null ? String.format("%.2f hours", s.avgResolutionHours) : "N/A (no data)");
    }

    public void displayStaffStreamsInsights(int premisesId, String departmentFilter) {
        List<StaffCandidate> staffList = fetchStaff(premisesId);

        if (staffList.isEmpty()) {
            System.out.println("[WARN] No staff members registered for this premises.");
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
        System.out.println("\n--- STAFF BY DEPARTMENT (STREAMS) ---");
        deptCounts.forEach((dept, count) -> System.out.println("  " + dept + " : " + count + " staff"));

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
            System.err.println("[ERR] Unable to count notifications: " + e.getMessage());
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
            System.err.println("[ERR] Unable to fetch notifications: " + e.getMessage());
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
                System.out.println("[OK] Notification #" + notificationId + " marked as read.");
                return true;
            }
            System.out.println("[WARN] Notification not found or does not belong to your account.");
        } catch (SQLException e) {
            System.err.println("[ERR] Failed to update notification: " + e.getMessage());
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
                System.out.println("[OK] " + updated + " notification(s) marked as read.");
            } else {
                System.out.println("[INFO] All notifications are already marked as read.");
            }
            return updated;
        } catch (SQLException e) {
            System.err.println("[ERR] Failed to mark notifications as read: " + e.getMessage());
        }
        return 0;
    }

}
