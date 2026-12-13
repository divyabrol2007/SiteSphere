import java.sql.SQLException;
import java.util.Scanner;

public class Main {

    static Scanner sc = new Scanner(System.in);
    static Management management = new Management();

    static int currentPremisesId;
    static User currentUser;

    public static void main(String[] args) {
        ConsoleUI.briefLoader("Initializing SiteSphere Database");
        try {
            Database.initializeDatabase();

        } catch (SQLException | ClassNotFoundException e) {

            ConsoleUI.error("Database connection failed!");
            ConsoleUI.error("Error: " + e.getMessage());

            return;
        }

        displayWelcome();

        boolean running = true;

        while (running) {

            displayMainMenu();

            int choice = readInt("Enter your choice: ");

            switch (choice) {

                case 1:
                    registerPremises();
                    break;

                case 2:
                    login();
                    break;

                case 3:
                    ConsoleUI.printBoxHeader(
                            "GOODBYE",
                            "Thank you for using SiteSphere Facility Management",
                            ConsoleUI.BRIGHT_CYAN);
                    ConsoleUI.printBoxFooter(ConsoleUI.BRIGHT_CYAN);
                    running = false;
                    break;

                default:
                    ConsoleUI.warning("Invalid choice! Please select a valid option.");
            }
        }

        sc.close();
    }

    static void displayWelcome() {
        ConsoleUI.printWelcomeBanner();
    }

    static void displayMainMenu() {
        String[] items = {
                "[1]  Register New Premises",
                "[2]  Login to Premises Portal",
                "[3]  Exit Application"
        };
        ConsoleUI.printMenu(
                "S I T E S P H E R E",
                "MAIN NAVIGATION PORTAL",
                "Select an action to continue",
                items,
                ConsoleUI.BRIGHT_CYAN,
                ConsoleUI.BRIGHT_CYAN);
    }

    static void registerPremises() {

        ConsoleUI.printSection("PREMISES REGISTRATION");

        String name = readNonEmptyLine("Enter Premises Name: ");
        String address = readNonEmptyLine("Enter Address: ");

        ConsoleUI.printSection("SELECT PREMISES CATEGORY");
        System.out.println("  [1] Hostel");
        System.out.println("  [2] Hospital");
        System.out.println("  [3] College");
        System.out.println("  [4] Office");
        System.out.println("  [5] Residential Society");
        System.out.println("  [6] Other");

        int categoryChoice = readInt("Enter Category (1-6): ");

        String category;

        switch (categoryChoice) {

            case 1:
                category = "Hostel";
                break;

            case 2:
                category = "Hospital";
                break;

            case 3:
                category = "College";
                break;

            case 4:
                category = "Office";
                break;

            case 5:
                category = "Residential Society";
                break;

            case 6:
                category = "Other";
                break;

            default:
                ConsoleUI.error("Invalid category selected!");
                return;
        }

        int premisesId = management.registerPremises(
                name,
                address,
                category
        );

        if (premisesId <= 0) {
            ConsoleUI.error("Premises registration failed!");
            return;
        }

        ConsoleUI.info("Your Premises ID: " + premisesId + " (save this for login)");

        ConsoleUI.printSection("CREATE ADMIN ACCOUNT");

        String adminName = readNonEmptyLine("Enter Admin Name: ");
        String email = readNonEmptyLine("Enter Admin Email: ");
        String password = readNonEmptyLine("Create Password: ");

        int adminId = management.registerUser(
                premisesId,
                adminName,
                email,
                password,
                "Admin"
        );

        if (adminId > 0) {
            ConsoleUI.success("Admin account ready! Admin ID: " + adminId);
            ConsoleUI.info("Keep your Premises ID (" + premisesId + ") for future login.");
        } else {
            ConsoleUI.error("Admin registration failed!");
        }
    }

    static void login() {

        ConsoleUI.printSection("PORTAL LOGIN");

        int premisesId = readInt("Enter Premises ID: ");
        String email = readNonEmptyLine("Enter Email: ");
        String password = readNonEmptyLine("Enter Password: ");

        ConsoleUI.briefLoader("Authenticating credentials");

        User user = management.loginUser(
                email,
                password,
                premisesId
        );

        if (user == null) {
            ConsoleUI.error("Invalid login credentials!");
            return;
        }

        currentPremisesId = premisesId;
        currentUser = user;

        ConsoleUI.success("Login successful! Welcome, " + user.getName() + ".");

        user.displayDetails();

        // Polymorphism and runtime type checking.
        if (user instanceof Admin) {

            adminMenu();

        } else if (user instanceof Occupant) {

            occupantMenu(user);

        } else if (user instanceof Staff) {

            staffMenu(user);
        }
    }

    // ==================================================
    // ADMIN DASHBOARD
    // ==================================================

    static void adminMenu() {

        boolean loggedIn = true;

        while (loggedIn) {

            int unread = (currentUser != null)
                    ? management.getUnreadNotificationCount(currentUser.getUserId())
                    : 0;
            String notifBadge = unread > 0
                    ? ConsoleUI.colorize(" [" + unread + " Unread]", ConsoleUI.BRIGHT_YELLOW)
                    : "";

            String[] items = {
                    "[1]   Register Maintenance Staff",
                    "[2]   Add Room",
                    "[3]   View All Complaints",
                    "[4]   Recommend Staff",
                    "[5]   Assign Best Available Staff",
                    "[6]   Assign Staff Using Thread",
                    "[7]   Assign Staff Using Runnable",
                    "[8]   Sort Staff by Rating (Bubble Sort)",
                    "[9]   Sort Staff by Experience (Merge Sort)",
                    "[10]  Sort Staff by Workload (Selection Sort)",
                    "[11]  Sort Staff by Availability (Insertion Sort)",
                    "[12]  Register Occupant",
                    "[13]  View Analytics Dashboard",
                    "[14]  Escalation Management",
                    "[15]  View Notifications" + notifBadge,
                    "[16]  Staff Analytics & Filter (Streams)",
                    "[0]   Logout"
            };

            ConsoleUI.printMenu(
                    "S I T E S P H E R E",
                    "ADMIN CONTROL CENTER",
                    "Premises #" + currentPremisesId
                            + (currentUser != null ? " | Admin: " + currentUser.getName() : ""),
                    items,
                    ConsoleUI.BRIGHT_CYAN,
                    ConsoleUI.BRIGHT_MAGENTA);

            int choice = readInt("Enter choice: ");

            switch (choice) {

                case 1:
                    registerStaffMenu();
                    break;

                case 2:
                    addRoomMenu();
                    break;

                case 3:
                    management.displayComplaints(currentPremisesId);
                    break;

                case 4:
                    management.recommendStaff(currentPremisesId);
                    break;

                case 5:
                    assignStaffDirectly();
                    break;

                case 6:
                    assignStaffUsingThread();
                    break;

                case 7:
                    assignStaffUsingRunnable();
                    break;

                case 8:
                    management.sortStaffByRating(currentPremisesId);
                    break;

                case 9:
                    management.sortStaffByExperience(currentPremisesId);
                    break;

                case 10:
                    management.sortStaffByWorkload(currentPremisesId);
                    break;

                case 11:
                    management.sortStaffByAvailability(currentPremisesId);
                    break;

                case 12:
                    registerOccupantMenu();
                    break;

                case 13:
                    management.displayAnalyticsDashboard(currentPremisesId);
                    break;

                case 14:
                    escalationManagementMenu();
                    break;

                case 15:
                    if (currentUser != null) {
                        notificationsMenu(currentUser);
                    }
                    break;

                case 16:
                    staffStreamsMenu();
                    break;

                case 0:
                    loggedIn = false;
                    currentUser = null;
                    ConsoleUI.success("Logged out successfully.");
                    break;

                default:
                    ConsoleUI.warning("Invalid choice! Please try again.");
            }
        }
    }

    static void escalationManagementMenu() {
        boolean back = false;
        while (!back) {
            String[] items = {
                    "[1]  Run Automatic Escalation Check Now",
                    "[2]  View Escalation Rules (config/escalation_rules.txt)",
                    "[3]  View Unresolved Critical Complaints",
                    "[0]  Back to Admin Dashboard"
            };
            ConsoleUI.printMenu(
                    "ESCALATION ENGINE",
                    "PRIORITY & SLA MANAGEMENT",
                    "Premises #" + currentPremisesId,
                    items,
                    ConsoleUI.BRIGHT_RED,
                    ConsoleUI.BRIGHT_YELLOW);

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1:
                    ConsoleUI.briefLoader("Scanning unresolved complaints");
                    management.runEscalationCheck(currentPremisesId);
                    break;
                case 2:
                    management.displayEscalationRules();
                    break;
                case 3:
                    management.displayUnresolvedCriticalComplaints(currentPremisesId);
                    break;
                case 0:
                    back = true;
                    break;
                default:
                    ConsoleUI.warning("Invalid choice!");
            }
        }
    }

    static void staffStreamsMenu() {
        ConsoleUI.printSection("STAFF STREAMS EXPLORER");
        System.out.print("Enter Department to filter (or press Enter for full Stream insights): ");
        String dept = sc.nextLine().trim();
        management.displayStaffStreamsInsights(currentPremisesId, dept);
    }

    // ==================================================
    // DIRECT STAFF ASSIGNMENT
    // ==================================================

    static void assignStaffDirectly() {

        int complaintId = readInt("Enter Complaint ID: ");

        boolean result =
                management.assignBestAvailableStaff(complaintId, currentPremisesId);

        if (result) {
            ConsoleUI.success("Assignment completed.");
        } else {
            ConsoleUI.warning("Assignment unsuccessful.");
        }
    }

    // ==================================================
    // STAFF ASSIGNMENT USING THREAD
    // ==================================================

    static void assignStaffUsingThread() {

        int complaintId = readInt("Enter Complaint ID: ");

        boolean result =
                management.assignUsingThread(complaintId, currentPremisesId);

        if (result) {
            ConsoleUI.success("Thread-based assignment completed.");
        } else {
            ConsoleUI.warning("Thread-based assignment unsuccessful.");
        }
    }

    // ==================================================
    // STAFF ASSIGNMENT USING RUNNABLE
    // ==================================================

    static void assignStaffUsingRunnable() {

        int complaintId = readInt("Enter Complaint ID: ");

        boolean result =
                management.assignUsingRunnable(complaintId, currentPremisesId);

        if (result) {
            ConsoleUI.success("Runnable-based assignment completed.");
        } else {
            ConsoleUI.warning("Runnable-based assignment unsuccessful.");
        }
    }

    // ==================================================
    // REGISTER MAINTENANCE STAFF
    // ==================================================

    static void registerStaffMenu() {

        ConsoleUI.printSection("STAFF REGISTRATION");

        String name = readNonEmptyLine("Enter Staff Name: ");
        String email = readNonEmptyLine("Enter Email: ");
        String password = readNonEmptyLine("Create Password: ");
        String department = readNonEmptyLine("Enter Department: ");
        int experience = readInt("Enter Years of Experience: ");

        management.registerStaff(
                currentPremisesId,
                name,
                email,
                password,
                department,
                experience
        );
    }

    // ==================================================
    // REGISTER OCCUPANT
    // ==================================================

    static void registerOccupantMenu() {

        ConsoleUI.printSection("OCCUPANT REGISTRATION");

        String name = readNonEmptyLine("Enter Occupant Name: ");
        String email = readNonEmptyLine("Enter Occupant Email: ");
        String password = readNonEmptyLine("Create Password: ");

        int occupantId = management.registerUser(
                currentPremisesId,
                name,
                email,
                password,
                "Occupant"
        );

        if (occupantId > 0) {
            ConsoleUI.success("Occupant registered successfully! Occupant ID: " + occupantId);
        } else {
            ConsoleUI.error("Occupant registration failed!");
        }
    }

    // ==================================================
    // ADD ROOM
    // ==================================================

    static void addRoomMenu() {

        ConsoleUI.printSection("ADD ROOM");

        String roomNumber = readNonEmptyLine("Enter Room Number: ");
        String roomType = readNonEmptyLine("Enter Room Type: ");
        int capacity = readInt("Enter Room Capacity: ");

        management.addRoom(
                currentPremisesId,
                roomNumber,
                roomType,
                capacity
        );
    }

    // ==================================================
    // OCCUPANT DASHBOARD
    // ==================================================

    static void occupantMenu(User user) {

        boolean loggedIn = true;

        while (loggedIn) {

            int unread = management.getUnreadNotificationCount(user.getUserId());
            String notifBadge = unread > 0
                    ? ConsoleUI.colorize(" [" + unread + " Unread]", ConsoleUI.BRIGHT_YELLOW)
                    : "";

            String[] items = {
                    "[1]  Register Complaint",
                    "[2]  View My Complaints",
                    "[3]  Submit Review",
                    "[4]  Give Tip",
                    "[5]  View Notifications" + notifBadge,
                    "[0]  Logout"
            };

            ConsoleUI.printMenu(
                    "S I T E S P H E R E",
                    "OCCUPANT SERVICE PORTAL",
                    "Premises #" + currentPremisesId + " | User: " + user.getName(),
                    items,
                    ConsoleUI.BRIGHT_BLUE,
                    ConsoleUI.BRIGHT_GREEN);

            int choice = readInt("Enter choice: ");

            switch (choice) {

                case 1:
                    registerComplaintMenu(user);
                    break;

                case 2:
                    management.displayOccupantComplaints(
                            currentPremisesId,
                            user.getUserId()
                    );
                    break;

                case 3:
                    addReviewMenu(user);
                    break;

                case 4:
                    addTipMenu(user);
                    break;

                case 5:
                    notificationsMenu(user);
                    break;

                case 0:
                    loggedIn = false;
                    currentUser = null;
                    ConsoleUI.success("Logged out successfully.");
                    break;

                default:
                    ConsoleUI.warning("Invalid choice!");
            }
        }
    }

    // ==================================================
    // REGISTER COMPLAINT
    // ==================================================

    static void registerComplaintMenu(User user) {

        ConsoleUI.printSection("REGISTER COMPLAINT");

        // Step 1: Display available rooms
        boolean roomsAvailable =
                management.displayRooms(currentPremisesId);

        if (!roomsAvailable) {
            ConsoleUI.warning("Please contact Admin to register a room first.");
            return;
        }

        // Step 2: Select Room ID
        int roomId = readInt("Enter Room ID from the list above: ");

        // Step 3: Complaint details
        String category = readNonEmptyLine("Enter Complaint Category: ");
        String description = readNonEmptyLine("Enter Description: ");

        // Step 4: Select priority
        ConsoleUI.printSection("SELECT PRIORITY LEVEL");
        System.out.println("  [1] " + ConsoleUI.formatPriority("Low"));
        System.out.println("  [2] " + ConsoleUI.formatPriority("Medium"));
        System.out.println("  [3] " + ConsoleUI.formatPriority("High"));
        System.out.println("  [4] " + ConsoleUI.formatPriority("Critical"));

        int priorityChoice = readInt("Enter choice (1-4): ");

        String priority;

        switch (priorityChoice) {

            case 1:
                priority = "Low";
                break;

            case 2:
                priority = "Medium";
                break;

            case 3:
                priority = "High";
                break;

            case 4:
                priority = "Critical";
                break;

            default:
                ConsoleUI.error("Invalid priority selected!");
                return;
        }

        // Step 5: Register complaint
        management.registerComplaint(
                currentPremisesId,
                roomId,
                user.getUserId(),
                category,
                description,
                priority
        );
    }

    // ==================================================
    // SUBMIT REVIEW
    // ==================================================

    static void addReviewMenu(User user) {

        ConsoleUI.printSection("SUBMIT REVIEW");

        int complaintId = readInt("Enter Complaint ID: ");
        double rating = readDouble("Enter Rating (1-5): ");
        String reviewText = readNonEmptyLine("Enter Review: ");

        management.addReview(
                complaintId,
                user.getUserId(),
                rating,
                reviewText
        );
    }

    // ==================================================
    // GIVE TIP
    // ==================================================

    static void addTipMenu(User user) {

        ConsoleUI.printSection("GIVE TIP");

        int complaintId = readInt("Enter Complaint ID: ");
        double amount = readDouble("Enter Tip Amount: ");

        management.addTip(
                complaintId,
                user.getUserId(),
                amount
        );
    }

    // ==================================================
    // STAFF DASHBOARD
    // ==================================================

    static void staffMenu(User user) {

        boolean loggedIn = true;

        while (loggedIn) {

            int unread = management.getUnreadNotificationCount(user.getUserId());
            String notifBadge = unread > 0
                    ? ConsoleUI.colorize(" [" + unread + " Unread]", ConsoleUI.BRIGHT_YELLOW)
                    : "";

            String[] items = {
                    "[1]  View My Assigned Complaints",
                    "[2]  Start Complaint",
                    "[3]  Complete Complaint",
                    "[4]  View Notifications" + notifBadge,
                    "[0]  Logout"
            };

            ConsoleUI.printMenu(
                    "S I T E S P H E R E",
                    "STAFF OPERATIONS HUB",
                    "Premises #" + currentPremisesId + " | Staff: " + user.getName(),
                    items,
                    ConsoleUI.BRIGHT_YELLOW,
                    ConsoleUI.BRIGHT_CYAN);

            int choice = readInt("Enter choice: ");

            switch (choice) {

                case 1:
                    management.displayStaffComplaints(
                            currentPremisesId,
                            user.getUserId()
                    );
                    break;

                case 2:
                    int startId = readInt("Enter Complaint ID: ");
                    management.startComplaint(startId, user.getUserId(), currentPremisesId);
                    break;

                case 3:
                    int completeId = readInt("Enter Complaint ID: ");
                    management.completeComplaint(completeId, user.getUserId(), currentPremisesId);
                    break;

                case 4:
                    notificationsMenu(user);
                    break;

                case 0:
                    loggedIn = false;
                    currentUser = null;
                    ConsoleUI.success("Logged out successfully.");
                    break;

                default:
                    ConsoleUI.warning("Invalid choice!");
            }
        }
    }

    // ==================================================
    // SHARED NOTIFICATIONS CENTER
    // ==================================================

    static void notificationsMenu(User user) {
        boolean back = false;
        while (!back) {
            int unread = management.getUnreadNotificationCount(user.getUserId());
            String[] items = {
                    "[1]  View Unread Notifications (" + unread + ")",
                    "[2]  View All Notifications",
                    "[3]  Mark Notification as Read",
                    "[4]  Mark All Notifications as Read",
                    "[0]  Back to Dashboard"
            };

            ConsoleUI.printMenu(
                    "NOTIFICATION CENTER",
                    user.getRole().toUpperCase() + " INBOX",
                    "Account: " + user.getName() + " | Unread: " + unread,
                    items,
                    ConsoleUI.BRIGHT_BLUE,
                    ConsoleUI.BRIGHT_YELLOW);

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1:
                    management.displayNotifications(user.getUserId(), true);
                    break;
                case 2:
                    management.displayNotifications(user.getUserId(), false);
                    break;
                case 3:
                    int notifId = readInt("Enter Notification ID to mark as read: ");
                    management.markNotificationAsRead(notifId, user.getUserId());
                    break;
                case 4:
                    management.markAllNotificationsAsRead(user.getUserId());
                    break;
                case 0:
                    back = true;
                    break;
                default:
                    ConsoleUI.warning("Invalid choice!");
            }
        }
    }

    // ==================================================
    // SAFE INPUT HELPERS
    // ==================================================

    static int readInt(String prompt) {
        while (true) {
            System.out.print(ConsoleUI.colorize("  > ", ConsoleUI.BRIGHT_CYAN) + prompt);
            String line = sc.nextLine().trim();
            try {
                return Integer.parseInt(line);
            } catch (NumberFormatException e) {
                ConsoleUI.warning("Please enter a valid whole number.");
            }
        }
    }

    static double readDouble(String prompt) {
        while (true) {
            System.out.print(ConsoleUI.colorize("  > ", ConsoleUI.BRIGHT_CYAN) + prompt);
            String line = sc.nextLine().trim();
            try {
                return Double.parseDouble(line);
            } catch (NumberFormatException e) {
                ConsoleUI.warning("Please enter a valid numeric value.");
            }
        }
    }

    static String readNonEmptyLine(String prompt) {
        while (true) {
            System.out.print(ConsoleUI.colorize("  > ", ConsoleUI.BRIGHT_CYAN) + prompt);
            String line = sc.nextLine().trim();
            if (!line.isEmpty()) {
                return line;
            }
            ConsoleUI.warning("Input cannot be empty. Please try again.");
        }
    }
}

// ==================================================
// REUSABLE CONSOLE FORMATTING & ANSI THEME UTILITIES
// ==================================================

class ConsoleUI {

    private static final boolean ANSI_ENABLED = detectAnsiSupport();
    private static final boolean UNICODE_ENABLED = detectUnicodeSupport();
    private static final int BOX_WIDTH = 62;

    private static final String TL = UNICODE_ENABLED ? "╔" : "+";
    private static final String TR = UNICODE_ENABLED ? "╗" : "+";
    private static final String BL = UNICODE_ENABLED ? "╚" : "+";
    private static final String BR = UNICODE_ENABLED ? "╝" : "+";
    private static final String ML = UNICODE_ENABLED ? "╠" : "+";
    private static final String MR = UNICODE_ENABLED ? "╣" : "+";
    private static final String H_LINE = UNICODE_ENABLED ? "═" : "=";
    private static final String V_LINE = UNICODE_ENABLED ? "║" : "|";
    private static final String THIN_LINE = UNICODE_ENABLED ? "─" : "-";
    private static final String BAR_FULL = UNICODE_ENABLED ? "█" : "#";
    private static final String BAR_EMPTY = UNICODE_ENABLED ? "░" : ".";

    static final String RESET = ANSI_ENABLED ? "\u001B[0m" : "";
    static final String BOLD = ANSI_ENABLED ? "\u001B[1m" : "";
    static final String DIM = ANSI_ENABLED ? "\u001B[2m" : "";

    static final String CYAN = ANSI_ENABLED ? "\u001B[36m" : "";
    static final String GREEN = ANSI_ENABLED ? "\u001B[32m" : "";
    static final String YELLOW = ANSI_ENABLED ? "\u001B[33m" : "";
    static final String RED = ANSI_ENABLED ? "\u001B[31m" : "";
    static final String BLUE = ANSI_ENABLED ? "\u001B[34m" : "";
    static final String MAGENTA = ANSI_ENABLED ? "\u001B[35m" : "";
    static final String WHITE = ANSI_ENABLED ? "\u001B[37m" : "";

    static final String BRIGHT_CYAN = ANSI_ENABLED ? "\u001B[96m" : "";
    static final String BRIGHT_GREEN = ANSI_ENABLED ? "\u001B[92m" : "";
    static final String BRIGHT_YELLOW = ANSI_ENABLED ? "\u001B[93m" : "";
    static final String BRIGHT_RED = ANSI_ENABLED ? "\u001B[91m" : "";
    static final String BRIGHT_BLUE = ANSI_ENABLED ? "\u001B[94m" : "";
    static final String BRIGHT_MAGENTA = ANSI_ENABLED ? "\u001B[95m" : "";

    private static boolean detectAnsiSupport() {
        String noColor = System.getenv("NO_COLOR");
        if (noColor != null && !noColor.isEmpty()) {
            return false;
        }
        String forceColor = System.getenv("FORCE_COLOR");
        if (forceColor != null && !forceColor.isEmpty()) {
            return true;
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.contains("win")) {
            return System.console() != null || System.getenv("TERM") != null;
        }
        return System.getenv("WT_SESSION") != null
                || System.getenv("TERM_PROGRAM") != null
                || System.getenv("TERM") != null
                || System.getenv("ANSICON") != null
                || "ON".equalsIgnoreCase(System.getenv("ConEmuANSI"));
    }

    private static boolean detectUnicodeSupport() {
        try {
            return System.out.charset().newEncoder().canEncode("╔═╗║╚╝╠╣─█░");
        } catch (Exception e) {
            return false;
        }
    }

    static String colorize(String text, String color) {
        if (text == null) {
            return "";
        }
        if (!ANSI_ENABLED || color == null || color.isEmpty()) {
            return text;
        }
        return color + text + RESET;
    }

    static String stripAnsi(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\\u001B\\[[0-9;]*m", "");
    }

    static String padRight(String text, int width) {
        int visibleLen = stripAnsi(text).length();
        if (visibleLen >= width) {
            return text;
        }
        return text + " ".repeat(width - visibleLen);
    }

    static String center(String text, int width) {
        int visibleLen = stripAnsi(text).length();
        if (visibleLen >= width) {
            return text;
        }
        int leftPad = (width - visibleLen) / 2;
        int rightPad = width - visibleLen - leftPad;
        return " ".repeat(leftPad) + text + " ".repeat(rightPad);
    }

    static void printWelcomeBanner() {
        System.out.println();
        System.out.println(colorize(TL + H_LINE.repeat(BOX_WIDTH) + TR, BRIGHT_CYAN));
        printBoxLine(colorize(center("S I T E S P H E R E", BOX_WIDTH), BOLD + BRIGHT_CYAN), BRIGHT_CYAN);
        printBoxLine(colorize(center("UNIVERSAL PREMISES & FACILITY MANAGEMENT", BOX_WIDTH), WHITE), BRIGHT_CYAN);
        printBoxDivider(BRIGHT_CYAN);
        printBoxLine(colorize(center("One Platform. Every Premises. Complete Control.", BOX_WIDTH), BRIGHT_BLUE), BRIGHT_CYAN);
        printBoxFooter(BRIGHT_CYAN);
    }

    static void printBoxHeader(String title, String subtitle, String borderColor) {
        System.out.println();
        System.out.println(colorize(TL + H_LINE.repeat(BOX_WIDTH) + TR, borderColor));
        printBoxLine(colorize(center(title, BOX_WIDTH), BOLD + BRIGHT_CYAN), borderColor);
        if (subtitle != null && !subtitle.isEmpty()) {
            printBoxLine(colorize(center(subtitle, BOX_WIDTH), DIM), borderColor);
        }
        printBoxDivider(borderColor);
    }

    static void printBoxLine(String content, String borderColor) {
        String padded = padRight(content, BOX_WIDTH);
        System.out.println(
                colorize(V_LINE, borderColor)
                + padded
                + colorize(V_LINE, borderColor));
    }

    static void printBoxDivider(String borderColor) {
        System.out.println(colorize(ML + H_LINE.repeat(BOX_WIDTH) + MR, borderColor));
    }

    static void printBoxFooter(String borderColor) {
        System.out.println(colorize(BL + H_LINE.repeat(BOX_WIDTH) + BR, borderColor));
    }

    static void printMenu(
            String headerTitle,
            String roleTitle,
            String subtitle,
            String[] items,
            String borderColor,
            String titleColor) {
        System.out.println();
        System.out.println(colorize(TL + H_LINE.repeat(BOX_WIDTH) + TR, borderColor));
        printBoxLine(colorize(center(headerTitle, BOX_WIDTH), BOLD + BRIGHT_CYAN), borderColor);
        if (subtitle != null && !subtitle.isEmpty()) {
            printBoxLine(colorize(center(subtitle, BOX_WIDTH), DIM), borderColor);
        }
        printBoxDivider(borderColor);
        printBoxLine("", borderColor);
        printBoxLine(colorize(center(roleTitle, BOX_WIDTH), BOLD + titleColor), borderColor);
        printBoxLine("", borderColor);
        for (String item : items) {
            printBoxLine("   " + item, borderColor);
        }
        printBoxLine("", borderColor);
        printBoxFooter(borderColor);
    }

    static void printSection(String title) {
        System.out.println();
        String bar = THIN_LINE.repeat(3) + " " + title + " ";
        int rem = Math.max(4, BOX_WIDTH + 2 - bar.length());
        System.out.println(colorize(bar + THIN_LINE.repeat(rem), BRIGHT_CYAN));
    }

    static void printThinSeparator() {
        System.out.println(colorize("  " + THIN_LINE.repeat(BOX_WIDTH - 2), DIM));
    }

    static void kv(String key, String value) {
        System.out.printf("  %s : %s%n",
                colorize(String.format("%-24s", key), BRIGHT_CYAN),
                value);
    }

    static void success(String msg) {
        System.out.println(colorize("  [OK]   ", BRIGHT_GREEN) + msg);
    }

    static void error(String msg) {
        System.out.println(colorize("  [ERR]  ", BRIGHT_RED) + msg);
    }

    static void warning(String msg) {
        System.out.println(colorize("  [WARN] ", BRIGHT_YELLOW) + msg);
    }

    static void info(String msg) {
        System.out.println(colorize("  [INFO] ", BRIGHT_BLUE) + msg);
    }

    static void highlight(String msg) {
        System.out.println(colorize(msg, BRIGHT_MAGENTA));
    }

    static String formatPriority(String priority) {
        if (priority == null) {
            return "N/A";
        }
        if (priority.equalsIgnoreCase("Critical") || priority.equalsIgnoreCase("Emergency")) {
            return colorize("[" + priority.toUpperCase() + "]", BRIGHT_RED);
        }
        if (priority.equalsIgnoreCase("High")) {
            return colorize("[HIGH]", BRIGHT_MAGENTA);
        }
        if (priority.equalsIgnoreCase("Medium")) {
            return colorize("[MEDIUM]", BRIGHT_YELLOW);
        }
        if (priority.equalsIgnoreCase("Low")) {
            return colorize("[LOW]", BRIGHT_GREEN);
        }
        return "[" + priority + "]";
    }

    static String formatStatus(String status) {
        if (status == null) {
            return "N/A";
        }
        if (status.equalsIgnoreCase("Pending")) {
            return colorize("[PENDING]", BRIGHT_YELLOW);
        }
        if (status.equalsIgnoreCase("Assigned")) {
            return colorize("[ASSIGNED]", BRIGHT_BLUE);
        }
        if (status.equalsIgnoreCase("In Progress")) {
            return colorize("[IN PROGRESS]", BRIGHT_CYAN);
        }
        if (status.equalsIgnoreCase("Resolved") || status.equalsIgnoreCase("Completed")) {
            return colorize("[RESOLVED]", BRIGHT_GREEN);
        }
        return "[" + status + "]";
    }

    static String formatAvailability(String availability) {
        if (availability == null) {
            return "N/A";
        }
        if (availability.equalsIgnoreCase("Available")) {
            return colorize("Available", BRIGHT_GREEN);
        }
        if (availability.equalsIgnoreCase("Busy")) {
            return colorize("Busy", BRIGHT_RED);
        }
        return availability;
    }

    static String formatNotificationType(String type) {
        if (type == null || type.isBlank()) {
            return colorize("[NOTICE]", BRIGHT_BLUE);
        }
        if (type.equalsIgnoreCase("ESCALATION")) {
            return colorize("[ESCALATION]", BRIGHT_RED);
        }
        if (type.equalsIgnoreCase("ASSIGNMENT")) {
            return colorize("[ASSIGNMENT]", BRIGHT_CYAN);
        }
        if (type.equalsIgnoreCase("COMPLAINT_RESOLVED")) {
            return colorize("[RESOLVED]", BRIGHT_GREEN);
        }
        if (type.equalsIgnoreCase("NEW_COMPLAINT")) {
            return colorize("[NEW COMPLAINT]", BRIGHT_YELLOW);
        }
        return colorize("[" + type.toUpperCase() + "]", BRIGHT_BLUE);
    }

    static String progressBar(String label, long count, long total, String color) {
        int barWidth = 18;
        double ratio = (total > 0) ? ((double) count / total) : 0.0;
        int filled = (int) Math.round(ratio * barWidth);
        filled = Math.max(0, Math.min(barWidth, filled));
        int pct = (total > 0) ? (int) Math.round(ratio * 100.0) : 0;

        String bar = colorize(BAR_FULL.repeat(filled), color)
                + colorize(BAR_EMPTY.repeat(barWidth - filled), DIM);

        return String.format("%-13s %s %3d%% (%d)", label, bar, pct, count);
    }

    static void briefLoader(String label) {
        if (System.console() == null || !ANSI_ENABLED) {
            info(label + "...");
            return;
        }
        char[] frames = { '|', '/', '-', '\\' };
        try {
            for (int i = 0; i < 4; i++) {
                System.out.print("\r  " + colorize("[" + frames[i] + "] ", BRIGHT_CYAN) + label + "...");
                Thread.sleep(60);
            }
            System.out.print("\r" + " ".repeat(label.length() + 14) + "\r");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
