import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Lightweight built-in HTTP server & JSON REST API for the SiteSphere Web UI.
 * Uses only the standard JDK HttpServer and existing Management/Database classes.
 */
public class WebServer {

    private static final int DEFAULT_PORT = 8080;
    private static final Management management = new Management();
    private static final Map<String, SessionData> sessions = new ConcurrentHashMap<>();
    private static Path webRoot;

    static class SessionData {
        final String token;
        final int userId;
        final int premisesId;
        final String role;
        final String name;
        final String email;

        SessionData(String token, int userId, int premisesId, String role, String name, String email) {
            this.token = token;
            this.userId = userId;
            this.premisesId = premisesId;
            this.role = role;
            this.name = name;
            this.email = email;
        }
    }

    public static void main(String[] args) {
        System.out.println("[INFO] Initializing SiteSphere Database...");
        try {
            Database.initializeDatabase();
        } catch (SQLException | ClassNotFoundException e) {
            System.err.println("[ERR] Database connection failed: " + e.getMessage());
            return;
        }

        webRoot = resolveWebRoot();
        if (webRoot == null) {
            System.err.println("[ERR] Could not find 'web' directory containing index.html.");
            return;
        }

        int port = resolvePort(args);
        boolean openBrowser = Arrays.stream(args).noneMatch("--no-browser"::equals);

        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            server.setExecutor(Executors.newFixedThreadPool(12));

            // Public & Auth APIs
            server.createContext("/api/premises", safe(WebServer::handlePremisesList));
            server.createContext("/api/register-premises", safe(WebServer::handleRegisterPremises));
            server.createContext("/api/login", safe(WebServer::handleLogin));
            server.createContext("/api/logout", safe(WebServer::handleLogout));
            server.createContext("/api/me", safe(WebServer::handleMe));

            // Admin APIs
            server.createContext("/api/admin/overview", safe(WebServer::handleAdminOverview));
            server.createContext("/api/admin/complaints", safe(WebServer::handleAdminComplaints));
            server.createContext("/api/admin/rooms", safe(WebServer::handleAdminRooms));
            server.createContext("/api/admin/staff", safe(WebServer::handleAdminStaff));
            server.createContext("/api/admin/occupants", safe(WebServer::handleAdminOccupants));
            server.createContext("/api/admin/assign", safe(WebServer::handleAdminAssign));
            server.createContext("/api/admin/escalate", safe(WebServer::handleAdminEscalate));

            // Occupant APIs
            server.createContext("/api/occupant/rooms", safe(WebServer::handleOccupantRooms));
            server.createContext("/api/occupant/complaints", safe(WebServer::handleOccupantComplaints));
            server.createContext("/api/occupant/reviews", safe(WebServer::handleOccupantReviews));
            server.createContext("/api/occupant/tips", safe(WebServer::handleOccupantTips));

            // Staff APIs
            server.createContext("/api/staff/complaints", safe(WebServer::handleStaffComplaints));
            server.createContext("/api/staff/start", safe(WebServer::handleStaffStart));
            server.createContext("/api/staff/complete", safe(WebServer::handleStaffComplete));

            // Shared Notification APIs
            server.createContext("/api/notifications/read-all", safe(WebServer::handleNotificationsReadAll));
            server.createContext("/api/notifications/read", safe(WebServer::handleNotificationsRead));
            server.createContext("/api/notifications", safe(WebServer::handleNotifications));

            // Static Frontend Files
            server.createContext("/", safe(WebServer::handleStatic));

            server.start();
            String url = "http://localhost:" + port;
            System.out.println("[OK] SiteSphere Web UI running at: " + url);
            System.out.println("[INFO] Serving frontend from: " + webRoot.toAbsolutePath());
            System.out.println("[INFO] Press Ctrl+C to stop the server.");

            if (openBrowser) {
                tryOpenBrowser(url);
            }
        } catch (IOException e) {
            System.err.println("[ERR] Failed to start WebServer on port " + port + ": " + e.getMessage());
        }
    }

    private static int resolvePort(String[] args) {
        for (String arg : args) {
            if (arg.startsWith("--port=")) {
                try {
                    return Integer.parseInt(arg.substring(7).trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            try {
                return Integer.parseInt(envPort.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return DEFAULT_PORT;
    }

    private static Path resolveWebRoot() {
        String[] candidates = { "web", "../web", "SiteSphere/web" };
        for (String candidate : candidates) {
            Path p = Path.of(candidate).toAbsolutePath().normalize();
            if (Files.isDirectory(p) && Files.isRegularFile(p.resolve("index.html"))) {
                return p;
            }
        }
        return null;
    }

    private static void tryOpenBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            }
        } catch (Exception ignored) {
        }
    }

    private static HttpHandler safe(HttpHandler delegate) {
        return exchange -> {
            try {
                delegate.handle(exchange);
            } catch (Exception e) {
                e.printStackTrace();
                try {
                    sendJson(exchange, 500, jsonError("Internal server error: " + e.getMessage()));
                } catch (IOException ignored) {
                }
            }
        };
    }

    // ==================================================
    // AUTHENTICATION & PREMISES HANDLERS
    // ==================================================

    private static void handlePremisesList(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        List<Management.PremisesInfo> list = management.fetchPremisesList();
        StringBuilder sb = new StringBuilder("{\"ok\":true,\"premises\":[");
        for (int i = 0; i < list.size(); i++) {
            Management.PremisesInfo p = list.get(i);
            if (i > 0) sb.append(',');
            sb.append('{')
              .append("\"premisesId\":").append(p.premisesId).append(',')
              .append("\"name\":").append(q(p.name)).append(',')
              .append("\"address\":").append(q(p.address)).append(',')
              .append("\"category\":").append(q(p.category))
              .append('}');
        }
        sb.append("]}");
        sendJson(ex, 200, sb.toString());
    }

    private static void handleRegisterPremises(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        Map<String, Object> body = readJsonBody(ex);
        String premisesName = str(body, "premisesName");
        String address = str(body, "address");
        String category = str(body, "category");
        String adminName = str(body, "adminName");
        String adminEmail = str(body, "adminEmail");
        String password = str(body, "password");

        if (isBlank(premisesName) || isBlank(address) || isBlank(category)
                || isBlank(adminName) || isBlank(adminEmail) || isBlank(password)) {
            sendJson(ex, 400, jsonError("All premises and admin fields are required."));
            return;
        }
        if (!Management.isValidEmail(adminEmail)) {
            sendJson(ex, 400, jsonError(Management.EMAIL_RULE_MSG));
            return;
        }

        int premisesId = management.registerPremises(premisesName, address, category);
        if (premisesId <= 0) {
            sendJson(ex, 400, jsonError("Premises registration failed."));
            return;
        }

        int adminId = management.registerUser(premisesId, adminName, adminEmail, password, "Admin");
        if (adminId <= 0) {
            sendJson(ex, 400, jsonError("Premises created (#" + premisesId + "), but admin registration failed."));
            return;
        }

        String json = "{"
                + "\"ok\":true,"
                + "\"premisesId\":" + premisesId + ","
                + "\"adminId\":" + adminId + ","
                + "\"message\":" + q("Premises #" + premisesId + " and Admin account created successfully!")
                + "}";
        sendJson(ex, 200, json);
    }

    private static void handleLogin(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        Map<String, Object> body = readJsonBody(ex);
        Integer premisesId = intVal(body, "premisesId");
        String email = str(body, "email");
        String password = str(body, "password");

        if (premisesId == null || premisesId <= 0 || isBlank(email) || isBlank(password)) {
            sendJson(ex, 400, jsonError("Premises ID, email, and password are required."));
            return;
        }

        User user = management.loginUser(email, password, premisesId);
        if (user == null) {
            sendJson(ex, 401, jsonError("Invalid Premises ID, email, or password."));
            return;
        }

        String token = UUID.randomUUID().toString();
        SessionData session = new SessionData(
                token, user.getUserId(), premisesId, user.getRole(), user.getName(), user.getEmail());
        sessions.put(token, session);

        StringBuilder sb = new StringBuilder("{");
        sb.append("\"ok\":true,")
          .append("\"token\":").append(q(token)).append(',')
          .append("\"user\":").append(buildUserJson(session));
        sb.append('}');
        sendJson(ex, 200, sb.toString());
    }

    private static void handleLogout(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        String token = getToken(ex);
        if (token != null) {
            sessions.remove(token);
        }
        sendJson(ex, 200, "{\"ok\":true,\"message\":\"Logged out successfully.\"}");
    }

    private static void handleMe(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, null);
        if (s == null) return;
        sendJson(ex, 200, "{\"ok\":true,\"user\":" + buildUserJson(s) + "}");
    }

    private static String buildUserJson(SessionData s) {
        String premisesName = management.fetchPremisesList().stream()
                .filter(p -> p.premisesId == s.premisesId)
                .map(p -> p.name)
                .findFirst()
                .orElse("Premises #" + s.premisesId);
        int unread = management.getUnreadNotificationCount(s.userId);

        StringBuilder sb = new StringBuilder("{");
        sb.append("\"userId\":").append(s.userId).append(',')
          .append("\"premisesId\":").append(s.premisesId).append(',')
          .append("\"premisesName\":").append(q(premisesName)).append(',')
          .append("\"name\":").append(q(s.name)).append(',')
          .append("\"email\":").append(q(s.email)).append(',')
          .append("\"role\":").append(q(s.role)).append(',')
          .append("\"unreadNotifications\":").append(unread);

        if ("Staff".equalsIgnoreCase(s.role)) {
            management.fetchStaff(s.premisesId).stream()
                    .filter(st -> st.userId == s.userId)
                    .findFirst()
                    .ifPresent(st -> sb.append(',')
                            .append("\"department\":").append(q(st.department)).append(',')
                            .append("\"experienceYears\":").append(st.experience).append(',')
                            .append("\"availability\":").append(q(st.availability)).append(',')
                            .append("\"averageRating\":").append(String.format(Locale.US, "%.2f", st.rating)).append(',')
                            .append("\"totalReviews\":").append(st.totalReviews).append(',')
                            .append("\"workload\":").append(st.workload));
        }

        sb.append('}');
        return sb.toString();
    }

    // ==================================================
    // ADMIN HANDLERS
    // ==================================================

    private static void handleAdminOverview(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        Management.AnalyticsSummary a = management.computeAnalytics(s.premisesId);
        Map<String, Integer> rules = management.loadEscalationRules();
        File configFile = management.resolveEscalationConfigFile();
        List<Management.ComplaintRecord> critical = management.getUnresolvedCriticalComplaints(s.premisesId);

        StringBuilder sb = new StringBuilder("{\"ok\":true,");
        sb.append("\"analytics\":{")
          .append("\"totalComplaints\":").append(a.totalComplaints).append(',')
          .append("\"pendingCount\":").append(a.pendingCount).append(',')
          .append("\"assignedCount\":").append(a.assignedCount).append(',')
          .append("\"inProgressCount\":").append(a.inProgressCount).append(',')
          .append("\"completedCount\":").append(a.completedCount).append(',')
          .append("\"unresolvedCount\":").append(a.unresolvedCount).append(',')
          .append("\"criticalCount\":").append(a.criticalCount).append(',')
          .append("\"highPriorityCount\":").append(a.highPriorityCount).append(',')
          .append("\"availableStaffCount\":").append(a.availableStaffCount).append(',')
          .append("\"busyStaffCount\":").append(a.busyStaffCount).append(',')
          .append("\"avgStaffRating\":").append(a.avgStaffRating != null ? String.format(Locale.US, "%.2f", a.avgStaffRating) : "null").append(',')
          .append("\"highRatedStaffCount\":").append(a.highRatedStaffCount).append(',')
          .append("\"topCategoryName\":").append(q(a.topCategoryName)).append(',')
          .append("\"topCategoryCount\":").append(a.topCategoryCount).append(',')
          .append("\"avgResolutionHours\":").append(a.avgResolutionHours != null ? String.format(Locale.US, "%.2f", a.avgResolutionHours) : "null").append(',')
          .append("\"priorityDist\":").append(mapToJson(a.priorityDist)).append(',')
          .append("\"statusDist\":").append(mapToJson(a.statusDist))
          .append("},");

        sb.append("\"escalationRules\":{")
          .append("\"source\":").append(q(configFile != null ? configFile.getPath() : "Fallback Defaults")).append(',')
          .append("\"thresholds\":").append(intMapToJson(rules))
          .append("},");

        sb.append("\"unresolvedCritical\":").append(complaintsToJson(critical, null));
        sb.append('}');
        sendJson(ex, 200, sb.toString());
    }

    private static void handleAdminComplaints(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        List<Management.ComplaintRecord> list = management.fetchComplaints(s.premisesId);
        sendJson(ex, 200, "{\"ok\":true,\"complaints\":" + complaintsToJson(list, null) + "}");
    }

    private static void handleAdminRooms(HttpExchange ex) throws IOException {
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            List<Room> rooms = management.fetchRooms(s.premisesId);
            sendJson(ex, 200, "{\"ok\":true,\"rooms\":" + roomsToJson(rooms) + "}");
            return;
        }
        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            Map<String, Object> body = readJsonBody(ex);
            String roomNumber = str(body, "roomNumber");
            String roomType = str(body, "roomType");
            Integer capacity = intVal(body, "capacity");
            if (capacity == null) {
                capacity = Management.SINGLE_SEAT_CAPACITY;
            }
            if (isBlank(roomNumber) || isBlank(roomType)) {
                sendJson(ex, 400, jsonError("Room number and room type are required."));
                return;
            }
            if (capacity != Management.SINGLE_SEAT_CAPACITY) {
                sendJson(ex, 400, jsonError("All rooms currently have single-seat capacity (1)."));
                return;
            }
            boolean added = management.addRoom(s.premisesId, roomNumber, roomType, Management.SINGLE_SEAT_CAPACITY);
            if (!added) {
                sendJson(ex, 400, jsonError("Could not add room (room number may already exist)."));
                return;
            }
            sendJson(ex, 200, "{\"ok\":true,\"message\":" + q("Room " + roomNumber.trim() + " added (Single Seat)!") + "}");
            return;
        }
        sendJson(ex, 405, jsonError("Method not allowed"));
    }

    private static void handleAdminStaff(HttpExchange ex) throws IOException {
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
            String sort = query.getOrDefault("sort", "recommended");
            String dept = query.getOrDefault("dept", "").trim();

            List<Management.StaffCandidate> list;
            String algorithmLabel;
            switch (sort.toLowerCase(Locale.ROOT)) {
                case "rating":
                    list = management.getStaffSortedByRating(s.premisesId);
                    algorithmLabel = "Bubble Sort (by Rating)";
                    break;
                case "experience":
                    list = management.getStaffSortedByExperience(s.premisesId);
                    algorithmLabel = "Merge Sort (by Experience)";
                    break;
                case "workload":
                    list = management.getStaffSortedByWorkload(s.premisesId);
                    algorithmLabel = "Selection Sort (by Workload)";
                    break;
                case "availability":
                    list = management.getStaffSortedByAvailability(s.premisesId);
                    algorithmLabel = "Insertion Sort (by Availability)";
                    break;
                default:
                    list = management.getRecommendedStaff(s.premisesId);
                    algorithmLabel = "Recommendation Engine (Score)";
                    break;
            }

            if (!dept.isEmpty()) {
                list = list.stream()
                        .filter(st -> st.department != null && st.department.equalsIgnoreCase(dept))
                        .collect(Collectors.toList());
            }

            Map<String, Long> deptCounts = management.countByKey(
                    management.fetchStaff(s.premisesId), st -> st.department);

            String json = "{"
                    + "\"ok\":true,"
                    + "\"algorithm\":" + q(algorithmLabel) + ","
                    + "\"departments\":" + mapToJson(deptCounts) + ","
                    + "\"staff\":" + staffToJson(list)
                    + "}";
            sendJson(ex, 200, json);
            return;
        }

        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            Map<String, Object> body = readJsonBody(ex);
            String name = str(body, "name");
            String email = str(body, "email");
            String password = str(body, "password");
            String department = str(body, "department");
            Integer experience = intVal(body, "experience");

            if (isBlank(name) || isBlank(email) || isBlank(password)
                    || isBlank(department) || experience == null || experience < 0) {
                sendJson(ex, 400, jsonError("Name, email, password, department, and non-negative experience are required."));
                return;
            }
            if (!Management.isValidEmail(email)) {
                sendJson(ex, 400, jsonError(Management.EMAIL_RULE_MSG));
                return;
            }

            int staffId = management.registerStaff(
                    s.premisesId, name, email, password, department, experience);
            if (staffId <= 0) {
                sendJson(ex, 400, jsonError("Staff registration failed (email may already exist in this premises)."));
                return;
            }
            sendJson(ex, 200, "{\"ok\":true,\"staffId\":" + staffId
                    + ",\"message\":" + q("Staff registered successfully! Staff ID: " + staffId) + "}");
            return;
        }

        sendJson(ex, 405, jsonError("Method not allowed"));
    }

    private static void handleAdminOccupants(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        String name = str(body, "name");
        String email = str(body, "email");
        String password = str(body, "password");
        String roomNumber = str(body, "roomNumber");

        if (isBlank(name) || isBlank(email) || isBlank(password) || isBlank(roomNumber)) {
            sendJson(ex, 400, jsonError("Occupant name, email, password, and an existing room number are required."));
            return;
        }
        if (!Management.isValidEmail(email)) {
            sendJson(ex, 400, jsonError(Management.EMAIL_RULE_MSG));
            return;
        }

        Management.OccupantRegistrationResult res = management.registerOccupantWithRoom(
                s.premisesId, name, email, password, roomNumber);
        if (!res.ok) {
            sendJson(ex, 400, jsonError(res.message));
            return;
        }
        sendJson(ex, 200, "{\"ok\":true,\"occupantId\":" + res.occupantId
                + ",\"roomId\":" + res.roomId
                + ",\"roomNumber\":" + q(res.roomNumber)
                + ",\"message\":" + q(res.message) + "}");
    }

    private static void handleAdminAssign(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer complaintId = intVal(body, "complaintId");
        String mode = str(body, "mode");
        if (complaintId == null || complaintId <= 0) {
            sendJson(ex, 400, jsonError("Valid Complaint ID is required."));
            return;
        }
        if (isBlank(mode)) mode = "direct";

        boolean assigned;
        String modeLabel;
        switch (mode.toLowerCase(Locale.ROOT)) {
            case "thread":
                assigned = management.assignUsingThread(complaintId, s.premisesId);
                modeLabel = "Thread";
                break;
            case "runnable":
                assigned = management.assignUsingRunnable(complaintId, s.premisesId);
                modeLabel = "Runnable";
                break;
            default:
                assigned = management.assignBestAvailableStaff(complaintId, s.premisesId);
                modeLabel = "Direct";
                break;
        }

        if (!assigned) {
            sendJson(ex, 400, jsonError(modeLabel + " assignment unsuccessful (complaint must be Pending and at least one staff must be Available)."));
            return;
        }
        sendJson(ex, 200, "{\"ok\":true,\"message\":" + q("Staff assigned via " + modeLabel + " mode!") + "}");
    }

    private static void handleAdminEscalate(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Admin");
        if (s == null) return;

        Management.EscalationResult res = management.runEscalationCheckWithResult(s.premisesId);
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"ok\":true,")
          .append("\"scanned\":").append(res.scanned).append(',')
          .append("\"escalated\":").append(res.escalated).append(',')
          .append("\"details\":[");
        for (int i = 0; i < res.details.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(q(res.details.get(i)));
        }
        sb.append("],\"message\":").append(q("Scanned " + res.scanned + " unresolved complaint(s); escalated " + res.escalated + "."));
        sb.append('}');
        sendJson(ex, 200, sb.toString());
    }

    // ==================================================
    // OCCUPANT HANDLERS
    // ==================================================

    private static void handleOccupantRooms(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Occupant");
        if (s == null) return;

        List<Room> rooms = management.fetchRoomsForOccupant(s.premisesId, s.userId);
        sendJson(ex, 200, "{\"ok\":true,\"rooms\":" + roomsToJson(rooms) + "}");
    }

    private static void handleOccupantComplaints(HttpExchange ex) throws IOException {
        SessionData s = requireAuth(ex, "Occupant");
        if (s == null) return;

        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            List<Management.ComplaintRecord> list = management.fetchComplaintsFiltered(
                    s.premisesId, s.userId, null);
            Set<Integer> reviewedIds = management.fetchReviewedComplaintIds(s.userId);
            sendJson(ex, 200, "{\"ok\":true,\"complaints\":" + complaintsToJson(list, reviewedIds) + "}");
            return;
        }

        if ("POST".equalsIgnoreCase(ex.getRequestMethod())) {
            Map<String, Object> body = readJsonBody(ex);
            Integer roomId = intVal(body, "roomId");
            String category = str(body, "category");
            String description = str(body, "description");
            String priority = str(body, "priority");

            if (roomId == null || roomId <= 0 || isBlank(category) || isBlank(description)) {
                sendJson(ex, 400, jsonError("Room, category, and description are required."));
                return;
            }
            if (isBlank(priority)) priority = "Medium";

            int id = management.registerComplaint(
                    s.premisesId, roomId, s.userId, category, description, priority);
            if (id <= 0) {
                sendJson(ex, 400, jsonError("Failed to register complaint. Please verify the selected room."));
                return;
            }
            sendJson(ex, 200, "{\"ok\":true,\"complaintId\":" + id
                    + ",\"message\":" + q("Complaint #" + id + " submitted successfully!") + "}");
            return;
        }

        sendJson(ex, 405, jsonError("Method not allowed"));
    }

    private static void handleOccupantReviews(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Occupant");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer complaintId = intVal(body, "complaintId");
        Double rating = doubleVal(body, "rating");
        String reviewText = str(body, "reviewText");

        if (complaintId == null || complaintId <= 0 || rating == null) {
            sendJson(ex, 400, jsonError("Complaint ID and rating (1-5) are required."));
            return;
        }

        Management.ActionResult res = management.addReviewResult(complaintId, s.userId, rating, reviewText);
        sendJson(ex, res.ok ? 200 : 400, "{\"ok\":" + res.ok + ",\"message\":" + q(res.message) + "}");
    }

    private static void handleOccupantTips(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Occupant");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer complaintId = intVal(body, "complaintId");
        Double amount = doubleVal(body, "amount");

        if (complaintId == null || complaintId <= 0 || amount == null) {
            sendJson(ex, 400, jsonError("Complaint ID and positive tip amount are required."));
            return;
        }

        Management.ActionResult res = management.addTipResult(complaintId, s.userId, amount);
        sendJson(ex, res.ok ? 200 : 400, "{\"ok\":" + res.ok + ",\"message\":" + q(res.message) + "}");
    }

    // ==================================================
    // STAFF HANDLERS
    // ==================================================

    private static void handleStaffComplaints(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Staff");
        if (s == null) return;

        List<Management.ComplaintRecord> list = management.fetchComplaintsFiltered(
                s.premisesId, null, s.userId);
        sendJson(ex, 200, "{\"ok\":true,\"complaints\":" + complaintsToJson(list, null) + "}");
    }

    private static void handleStaffStart(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Staff");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer complaintId = intVal(body, "complaintId");
        if (complaintId == null || complaintId <= 0) {
            sendJson(ex, 400, jsonError("Valid Complaint ID is required."));
            return;
        }

        Management.ActionResult res = management.startComplaintResult(complaintId, s.userId, s.premisesId);
        sendJson(ex, res.ok ? 200 : 400, "{\"ok\":" + res.ok + ",\"message\":" + q(res.message) + "}");
    }

    private static void handleStaffComplete(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, "Staff");
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer complaintId = intVal(body, "complaintId");
        if (complaintId == null || complaintId <= 0) {
            sendJson(ex, 400, jsonError("Valid Complaint ID is required."));
            return;
        }

        Management.ActionResult res = management.completeComplaintResult(complaintId, s.userId, s.premisesId);
        sendJson(ex, res.ok ? 200 : 400, "{\"ok\":" + res.ok + ",\"message\":" + q(res.message) + "}");
    }

    // ==================================================
    // NOTIFICATION HANDLERS
    // ==================================================

    private static void handleNotifications(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, null);
        if (s == null) return;

        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());
        boolean unreadOnly = "true".equalsIgnoreCase(query.get("unreadOnly"));
        List<Management.NotificationItem> items = management.fetchNotifications(s.userId, unreadOnly);
        int unreadCount = management.getUnreadNotificationCount(s.userId);

        StringBuilder sb = new StringBuilder("{");
        sb.append("\"ok\":true,\"unreadCount\":").append(unreadCount).append(",\"notifications\":[");
        for (int i = 0; i < items.size(); i++) {
            Management.NotificationItem n = items.get(i);
            if (i > 0) sb.append(',');
            sb.append('{')
              .append("\"notificationId\":").append(n.notificationId).append(',')
              .append("\"message\":").append(q(n.message)).append(',')
              .append("\"type\":").append(q(n.notificationType)).append(',')
              .append("\"isRead\":").append(n.isRead).append(',')
              .append("\"createdAt\":").append(q(fmtTs(n.createdAt)))
              .append('}');
        }
        sb.append("]}");
        sendJson(ex, 200, sb.toString());
    }

    private static void handleNotificationsRead(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, null);
        if (s == null) return;

        Map<String, Object> body = readJsonBody(ex);
        Integer notifId = intVal(body, "notificationId");
        if (notifId == null || notifId <= 0) {
            sendJson(ex, 400, jsonError("Valid notificationId is required."));
            return;
        }
        boolean updated = management.markNotificationAsRead(notifId, s.userId);
        int unreadCount = management.getUnreadNotificationCount(s.userId);
        sendJson(ex, updated ? 200 : 404,
                "{\"ok\":" + updated + ",\"unreadCount\":" + unreadCount + ",\"message\":"
                        + q(updated ? "Notification marked as read." : "Notification not found.") + "}");
    }

    private static void handleNotificationsReadAll(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        SessionData s = requireAuth(ex, null);
        if (s == null) return;

        int updated = management.markAllNotificationsAsRead(s.userId);
        sendJson(ex, 200, "{\"ok\":true,\"updated\":" + updated + ",\"unreadCount\":0,\"message\":"
                + q(updated > 0 ? updated + " notification(s) marked as read." : "All notifications are already read.") + "}");
    }

    // ==================================================
    // STATIC FILE SERVING
    // ==================================================

    private static void handleStatic(HttpExchange ex) throws IOException {
        if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
            sendJson(ex, 405, jsonError("Method not allowed"));
            return;
        }
        String rawPath = ex.getRequestURI().getPath();
        if (rawPath == null || rawPath.equals("/") || rawPath.isEmpty()) {
            rawPath = "/index.html";
        }
        if (rawPath.startsWith("/api/")) {
            sendJson(ex, 404, jsonError("API endpoint not found"));
            return;
        }

        String relative = rawPath.startsWith("/") ? rawPath.substring(1) : rawPath;
        Path target = webRoot.resolve(relative).normalize();
        if (!target.startsWith(webRoot) || !Files.isRegularFile(target)) {
            byte[] notFound = "404 Not Found".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.sendResponseHeaders(404, notFound.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(notFound);
            }
            return;
        }

        byte[] bytes = Files.readAllBytes(target);
        Headers headers = ex.getResponseHeaders();
        headers.set("Content-Type", contentType(target.getFileName().toString()));
        headers.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String contentType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    // ==================================================
    // AUTH & HTTP HELPERS
    // ==================================================

    private static SessionData requireAuth(HttpExchange ex, String requiredRole) throws IOException {
        String token = getToken(ex);
        if (token == null || !sessions.containsKey(token)) {
            sendJson(ex, 401, jsonError("Please log in to continue."));
            return null;
        }
        SessionData s = sessions.get(token);
        if (requiredRole != null && !requiredRole.equalsIgnoreCase(s.role)) {
            sendJson(ex, 403, jsonError("Forbidden: requires " + requiredRole + " role."));
            return null;
        }
        return s;
    }

    private static String getToken(HttpExchange ex) {
        String token = ex.getRequestHeaders().getFirst("X-Session-Token");
        if (token != null && !token.isBlank()) {
            return token.trim();
        }
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return null;
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers headers = ex.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String jsonError(String message) {
        return "{\"ok\":false,\"message\":" + q(message) + "}";
    }

    // ==================================================
    // JSON SERIALIZERS
    // ==================================================

    private static String complaintsToJson(List<Management.ComplaintRecord> list, Set<Integer> reviewedIds) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            Management.ComplaintRecord c = list.get(i);
            if (i > 0) sb.append(',');
            boolean reviewed = reviewedIds != null && reviewedIds.contains(c.complaintId);
            sb.append('{')
              .append("\"complaintId\":").append(c.complaintId).append(',')
              .append("\"premisesId\":").append(c.premisesId).append(',')
              .append("\"roomId\":").append(c.roomId).append(',')
              .append("\"roomNumber\":").append(q(c.roomNumber)).append(',')
              .append("\"occupantId\":").append(c.occupantId).append(',')
              .append("\"occupantName\":").append(q(c.occupantName)).append(',')
              .append("\"assignedStaffId\":").append(c.assignedStaffId != null ? c.assignedStaffId : "null").append(',')
              .append("\"staffName\":").append(q(c.staffName)).append(',')
              .append("\"category\":").append(q(c.category)).append(',')
              .append("\"description\":").append(q(c.description)).append(',')
              .append("\"priority\":").append(q(c.priority)).append(',')
              .append("\"status\":").append(q(c.status)).append(',')
              .append("\"escalationCount\":").append(c.escalationCount).append(',')
              .append("\"createdAt\":").append(q(fmtTs(c.createdAt))).append(',')
              .append("\"updatedAt\":").append(q(fmtTs(c.updatedAt))).append(',')
              .append("\"resolvedAt\":").append(q(fmtTs(c.resolvedAt))).append(',')
              .append("\"reviewed\":").append(reviewed)
              .append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    private static String roomsToJson(List<Room> rooms) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < rooms.size(); i++) {
            Room r = rooms.get(i);
            if (i > 0) sb.append(',');
            sb.append('{')
              .append("\"roomId\":").append(r.getRoomId()).append(',')
              .append("\"roomNumber\":").append(q(r.getRoomNumber())).append(',')
              .append("\"roomType\":").append(q(r.getRoomType())).append(',')
              .append("\"capacity\":").append(r.getCapacity()).append(',')
              .append("\"occupantId\":").append(r.getOccupantId() == null ? "null" : r.getOccupantId()).append(',')
              .append("\"occupantName\":").append(q(r.getOccupantName()))
              .append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    private static String staffToJson(List<Management.StaffCandidate> list) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            Management.StaffCandidate st = list.get(i);
            if (i > 0) sb.append(',');
            double score = st.getScore();
            sb.append('{')
              .append("\"userId\":").append(st.userId).append(',')
              .append("\"name\":").append(q(st.name)).append(',')
              .append("\"department\":").append(q(st.department)).append(',')
              .append("\"experience\":").append(st.experience).append(',')
              .append("\"availability\":").append(q(st.availability)).append(',')
              .append("\"rating\":").append(String.format(Locale.US, "%.2f", st.rating)).append(',')
              .append("\"totalReviews\":").append(st.totalReviews).append(',')
              .append("\"workload\":").append(st.workload).append(',')
              .append("\"score\":").append(score >= 0 ? String.format(Locale.US, "%.2f", score) : "null")
              .append('}');
        }
        sb.append(']');
        return sb.toString();
    }

    private static String mapToJson(Map<String, Long> map) {
        StringBuilder sb = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Long> e : map.entrySet()) {
            if (i++ > 0) sb.append(',');
            sb.append(q(e.getKey())).append(':').append(e.getValue());
        }
        sb.append('}');
        return sb.toString();
    }

    private static String intMapToJson(Map<String, Integer> map) {
        StringBuilder sb = new StringBuilder("{");
        int i = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (i++ > 0) sb.append(',');
            sb.append(q(e.getKey())).append(':').append(e.getValue());
        }
        sb.append('}');
        return sb.toString();
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String fmtTs(Timestamp ts) {
        if (ts == null) return null;
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(ts);
    }

    // ==================================================
    // REQUEST PARSING HELPERS
    // ==================================================

    private static Map<String, Object> readJsonBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (raw.isEmpty()) {
                return Collections.emptyMap();
            }
            Object parsed = new JsonParser(raw).parseValue();
            if (parsed instanceof Map<?, ?> map) {
                Map<String, Object> result = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    result.put(String.valueOf(e.getKey()), e.getValue());
                }
                return result;
            }
            return Collections.emptyMap();
        } catch (IllegalArgumentException e) {
            return Collections.emptyMap();
        }
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return map;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static String str(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val == null ? null : String.valueOf(val).trim();
    }

    private static Integer intVal(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val == null) return null;
        if (val instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double doubleVal(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val == null) return null;
        if (val instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Minimal recursive-descent JSON parser for flat/nested request objects.
     */
    private static class JsonParser {
        private final String src;
        private int pos = 0;

        JsonParser(String src) {
            this.src = src;
        }

        Object parseValue() {
            skipWs();
            if (pos >= src.length()) throw new IllegalArgumentException("Unexpected end");
            char c = src.charAt(pos);
            if (c == '{') return parseObject();
            if (c == '[') return parseArray();
            if (c == '"') return parseString();
            if (c == 't' || c == 'f') return parseBoolean();
            if (c == 'n') return parseNull();
            if (c == '-' || Character.isDigit(c)) return parseNumber();
            throw new IllegalArgumentException("Unexpected char: " + c);
        }

        private Map<String, Object> parseObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // '{'
            skipWs();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (pos < src.length()) {
                skipWs();
                String key = parseString();
                skipWs();
                expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWs();
                if (peek(',')) {
                    pos++;
                } else if (peek('}')) {
                    pos++;
                    return map;
                } else {
                    throw new IllegalArgumentException("Expected , or }");
                }
            }
            throw new IllegalArgumentException("Unterminated object");
        }

        private List<Object> parseArray() {
            List<Object> list = new ArrayList<>();
            pos++; // '['
            skipWs();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (pos < src.length()) {
                list.add(parseValue());
                skipWs();
                if (peek(',')) {
                    pos++;
                } else if (peek(']')) {
                    pos++;
                    return list;
                } else {
                    throw new IllegalArgumentException("Expected , or ]");
                }
            }
            throw new IllegalArgumentException("Unterminated array");
        }

        private String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= src.length()) throw new IllegalArgumentException("Bad escape");
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            String hex = src.substring(pos, pos + 4);
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                            break;
                        default:
                            sb.append(esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        private Boolean parseBoolean() {
            if (src.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (src.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException("Invalid boolean");
        }

        private Object parseNull() {
            if (src.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            throw new IllegalArgumentException("Invalid null");
        }

        private Number parseNumber() {
            int start = pos;
            if (src.charAt(pos) == '-') pos++;
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            boolean isFloat = false;
            if (pos < src.length() && src.charAt(pos) == '.') {
                isFloat = true;
                pos++;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            }
            if (pos < src.length() && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
                isFloat = true;
                pos++;
                if (pos < src.length() && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) pos++;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            }
            String num = src.substring(start, pos);
            return isFloat ? Double.parseDouble(num) : Long.parseLong(num);
        }

        private void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
        }

        private boolean peek(char c) {
            return pos < src.length() && src.charAt(pos) == c;
        }

        private void expect(char c) {
            if (pos >= src.length() || src.charAt(pos) != c) {
                throw new IllegalArgumentException("Expected " + c);
            }
            pos++;
        }
    }
}
