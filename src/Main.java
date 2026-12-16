import java.util.*;
import java.sql.SQLException;
import java.util.Scanner;

public class Main {

    static Scanner sc = new Scanner(System.in);
    static Management management = new Management();

    static int currentPremisesId;
    static User currentUser;

    public static void main(String[] args) {
        System.out.println("[INFO] Initializing SiteSphere Database...");
        try {
            Database.initializeDatabase();
        } catch (SQLException | ClassNotFoundException e) {
            System.err.println("[ERR] Database connection failed!");
            System.err.println("[ERR] Error: " + e.getMessage());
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
                    System.out.println("Thank you for using SiteSphere Facility Management. Goodbye!");
                    running = false;
                    break;
                default:
                    System.out.println("[WARN] Invalid choice! Please select a valid option.");
            }
        }

        sc.close();
    }

    static void displayWelcome() {
        System.out.println("\n=== SITESPHERE - UNIVERSAL PREMISES & FACILITY MANAGEMENT ===");
    }

    static void displayMainMenu() {
        System.out.println("\n--- MAIN NAVIGATION PORTAL ---");
        System.out.println("  [1] Register New Premises");
        System.out.println("  [2] Login to Premises Portal");
        System.out.println("  [3] Exit Application");
    }

    static void registerPremises() {
        System.out.println("\n--- PREMISES REGISTRATION ---");

        String name = readNonEmptyLine("Enter Premises Name: ");
        String address = readNonEmptyLine("Enter Address: ");

        System.out.println("\n--- SELECT PREMISES CATEGORY ---");
        System.out.println("  [1] Hostel");
        System.out.println("  [2] Hospital");
        System.out.println("  [3] College");
        System.out.println("  [4] Office");
        System.out.println("  [5] Residential Society");
        System.out.println("  [6] Other");

        int categoryChoice = readInt("Enter Category (1-6): ");
        String category;

        switch (categoryChoice) {
            case 1: category = "Hostel"; break;
            case 2: category = "Hospital"; break;
            case 3: category = "College"; break;
            case 4: category = "Office"; break;
            case 5: category = "Residential Society"; break;
            case 6: category = "Other"; break;
            default:
                System.err.println("[ERR] Invalid category selected!");
                return;
        }

        int premisesId = management.registerPremises(name, address, category);
        if (premisesId <= 0) {
            System.err.println("[ERR] Premises registration failed!");
            return;
        }

        System.out.println("[INFO] Your Premises ID: " + premisesId + " (save this for login)");
        System.out.println("\n--- CREATE ADMIN ACCOUNT ---");

        String adminName = readNonEmptyLine("Enter Admin Name: ");
        String email = readValidEmail("Enter Admin Email: ");
        String password = readNonEmptyLine("Create Password: ");

        int adminId = management.registerUser(premisesId, adminName, email, password, "Admin");
        if (adminId > 0) {
            System.out.println("[OK] Admin account ready! Admin ID: " + adminId);
            System.out.println("[INFO] Keep your Premises ID (" + premisesId + ") for future login.");
        } else {
            System.err.println("[ERR] Admin registration failed!");
        }
    }

    static void login() {
        System.out.println("\n--- PORTAL LOGIN ---");

        int premisesId = readInt("Enter Premises ID: ");
        String email = readNonEmptyLine("Enter Email: ");
        String password = readNonEmptyLine("Enter Password: ");

        User user = management.loginUser(email, password, premisesId);
        if (user == null) {
            System.err.println("[ERR] Invalid login credentials!");
            return;
        }

        currentPremisesId = premisesId;
        currentUser = user;

        System.out.println("[OK] Login successful! Welcome, " + user.getName() + ".");
        user.displayDetails();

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
            String notifBadge = unread > 0 ? " [" + unread + " Unread]" : "";

            System.out.println("\n--- ADMIN CONTROL CENTER (Premises #" + currentPremisesId
                    + (currentUser != null ? " | Admin: " + currentUser.getName() : "") + ") ---");
            System.out.println("  [1]   Register Maintenance Staff");
            System.out.println("  [2]   Add Room");
            System.out.println("  [3]   View All Complaints");
            System.out.println("  [4]   Recommend Staff");
            System.out.println("  [5]   Assign Best Available Staff");
            System.out.println("  [6]   Assign Staff Using Thread");
            System.out.println("  [7]   Assign Staff Using Runnable");
            System.out.println("  [8]   Sort Staff by Rating (Bubble Sort)");
            System.out.println("  [9]   Sort Staff by Experience (Merge Sort)");
            System.out.println("  [10]  Sort Staff by Workload (Selection Sort)");
            System.out.println("  [11]  Sort Staff by Availability (Insertion Sort)");
            System.out.println("  [12]  Register Occupant");
            System.out.println("  [13]  View Analytics Dashboard");
            System.out.println("  [14]  Escalation Management");
            System.out.println("  [15]  View Notifications" + notifBadge);
            System.out.println("  [16]  Staff Analytics & Filter (Streams)");
            System.out.println("  [0]   Logout");

            int choice = readInt("Enter choice: ");

            switch (choice) {
                case 1: registerStaffMenu(); break;
                case 2: addRoomMenu(); break;
                case 3: management.displayComplaints(currentPremisesId); break;
                case 4: management.recommendStaff(currentPremisesId); break;
                case 5: assignStaffDirectly(); break;
                case 6: assignStaffUsingThread(); break;
                case 7: assignStaffUsingRunnable(); break;
                case 8: management.sortStaffByRating(currentPremisesId); break;
                case 9: management.sortStaffByExperience(currentPremisesId); break;
                case 10: management.sortStaffByWorkload(currentPremisesId); break;
                case 11: management.sortStaffByAvailability(currentPremisesId); break;
                case 12: registerOccupantMenu(); break;
                case 13: management.displayAnalyticsDashboard(currentPremisesId); break;
                case 14: escalationManagementMenu(); break;
                case 15:
                    if (currentUser != null) notificationsMenu(currentUser);
                    break;
                case 16: staffStreamsMenu(); break;
                case 0:
                    loggedIn = false;
                    currentUser = null;
                    System.out.println("[OK] Logged out successfully.");
                    break;
                default:
                    System.out.println("[WARN] Invalid choice! Please try again.");
            }
        }
    }

    static void escalationManagementMenu() {
        boolean back = false;
        while (!back) {
            System.out.println("\n--- ESCALATION ENGINE (Premises #" + currentPremisesId + ") ---");
            System.out.println("  [1] Run Automatic Escalation Check Now");
            System.out.println("  [2] View Escalation Rules (config/escalation_rules.txt)");
            System.out.println("  [3] View Unresolved Critical Complaints");
            System.out.println("  [0] Back to Admin Dashboard");

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1: management.runEscalationCheck(currentPremisesId); break;
                case 2: management.displayEscalationRules(); break;
                case 3: management.displayUnresolvedCriticalComplaints(currentPremisesId); break;
                case 0: back = true; break;
                default: System.out.println("[WARN] Invalid choice!");
            }
        }
    }

    static void staffStreamsMenu() {
        System.out.println("\n--- STAFF STREAMS EXPLORER ---");
        System.out.print("Enter Department to filter (or press Enter for full Stream insights): ");
        String dept = sc.nextLine().trim();
        management.displayStaffStreamsInsights(currentPremisesId, dept);
    }

    static void assignStaffDirectly() {
        int complaintId = readInt("Enter Complaint ID: ");
        boolean result = management.assignBestAvailableStaff(complaintId, currentPremisesId);
        System.out.println(result ? "[OK] Assignment completed." : "[WARN] Assignment unsuccessful.");
    }

    static void assignStaffUsingThread() {
        int complaintId = readInt("Enter Complaint ID: ");
        boolean result = management.assignUsingThread(complaintId, currentPremisesId);
        System.out.println(result ? "[OK] Thread-based assignment completed." : "[WARN] Thread-based assignment unsuccessful.");
    }

    static void assignStaffUsingRunnable() {
        int complaintId = readInt("Enter Complaint ID: ");
        boolean result = management.assignUsingRunnable(complaintId, currentPremisesId);
        System.out.println(result ? "[OK] Runnable-based assignment completed." : "[WARN] Runnable-based assignment unsuccessful.");
    }

    static void registerStaffMenu() {
        System.out.println("\n--- STAFF REGISTRATION ---");
        String name = readNonEmptyLine("Enter Staff Name: ");
        String email = readValidEmail("Enter Email: ");
        String password = readNonEmptyLine("Create Password: ");
        String department = readNonEmptyLine("Enter Department: ");
        int experience = readInt("Enter Years of Experience: ");

        management.registerStaff(currentPremisesId, name, email, password, department, experience);
    }

    static void registerOccupantMenu() {
        System.out.println("\n--- OCCUPANT REGISTRATION ---");
        java.util.List<Room> rooms = management.fetchRooms(currentPremisesId);
        boolean hasVacant = rooms.stream().anyMatch(r -> r.getOccupantId() == null);
        if (!hasVacant) {
            System.out.println("[WARN] No vacant single-seat rooms exist in this premises. Please add a room first.");
            return;
        }
        management.displayRooms(currentPremisesId);

        String name = readNonEmptyLine("Enter Occupant Name: ");
        String email = readValidEmail("Enter Occupant Email: ");
        String password = readNonEmptyLine("Create Password: ");
        String roomNumber = readNonEmptyLine("Enter Existing Vacant Room Number: ");

        Management.OccupantRegistrationResult res = management.registerOccupantWithRoom(
                currentPremisesId, name, email, password, roomNumber);
        if (res.ok) {
            System.out.println("[OK] " + res.message);
        } else {
            System.err.println("[ERR] " + res.message);
        }
    }

    static void addRoomMenu() {
        System.out.println("\n--- ADD ROOM (SINGLE SEAT CAPACITY) ---");
        String roomNumber = readNonEmptyLine("Enter Room Number: ");
        String roomType = readNonEmptyLine("Enter Room Type: ");
        System.out.println("  Room Capacity: " + Management.SINGLE_SEAT_CAPACITY + " (Single Seat)");

        management.addRoom(currentPremisesId, roomNumber, roomType, Management.SINGLE_SEAT_CAPACITY);
    }

    // ==================================================
    // OCCUPANT DASHBOARD BY ARNAV GARG
    // ==================================================

    static void occupantMenu(User user) {
        boolean loggedIn = true;

        while (loggedIn) {
            int unread = management.getUnreadNotificationCount(user.getUserId());
            String notifBadge = unread > 0 ? " [" + unread + " Unread]" : "";

            System.out.println("\n--- OCCUPANT SERVICE PORTAL (Premises #" + currentPremisesId
                    + " | User: " + user.getName() + ") ---");
            System.out.println("  [1] Register Complaint");
            System.out.println("  [2] View My Complaints");
            System.out.println("  [3] Submit Review");
            System.out.println("  [4] Give Tip");
            System.out.println("  [5] View Notifications" + notifBadge);
            System.out.println("  [0] Logout");

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1: registerComplaintMenu(user); break;
                case 2: management.displayOccupantComplaints(currentPremisesId, user.getUserId()); break;
                case 3: addReviewMenu(user); break;
                case 4: addTipMenu(user); break;
                case 5: notificationsMenu(user); break;
                case 0:
                    loggedIn = false;
                    currentUser = null;
                    System.out.println("[OK] Logged out successfully.");
                    break;
                default:
                    System.out.println("[WARN] Invalid choice!");
            }
        }
    }

    static void registerComplaintMenu(User user) {
        System.out.println("\n--- REGISTER COMPLAINT ---");
        boolean roomsAvailable = management.displayRoomsForOccupant(currentPremisesId, user.getUserId());
        if (!roomsAvailable) {
            System.out.println("[WARN] Please contact Admin to register a room first.");
            return;
        }

        int roomId = readInt("Enter Room ID from the list above: ");
        String category = readNonEmptyLine("Enter Complaint Category: ");
        String description = readNonEmptyLine("Enter Description: ");

        System.out.println("\n--- SELECT PRIORITY LEVEL ---");
        System.out.println("  [1] Low");
        System.out.println("  [2] Medium");
        System.out.println("  [3] High");
        System.out.println("  [4] Critical");

        int priorityChoice = readInt("Enter choice (1-4): ");
        String priority;
        switch (priorityChoice) {
            case 1: priority = "Low"; break;
            case 2: priority = "Medium"; break;
            case 3: priority = "High"; break;
            case 4: priority = "Critical"; break;
            default:
                System.err.println("[ERR] Invalid priority selected!");
                return;
        }

        management.registerComplaint(
                currentPremisesId, roomId, user.getUserId(), category, description, priority);
    }

    static void addReviewMenu(User user) {
        System.out.println("\n--- SUBMIT REVIEW ---");
        int complaintId = readInt("Enter Complaint ID: ");
        double rating = readDouble("Enter Rating (1-5): ");
        String reviewText = readNonEmptyLine("Enter Review: ");

        management.addReview(complaintId, user.getUserId(), rating, reviewText);
    }

    static void addTipMenu(User user) {
        System.out.println("\n--- GIVE TIP ---");
        int complaintId = readInt("Enter Complaint ID: ");
        double amount = readDouble("Enter Tip Amount: ");


        
        management.addTip(complaintId, user.getUserId(), amount);
    }

    // ==================================================
    // STAFF DASHBOARD BY ARNAV GARG
    // ==================================================

    static void staffMenu(User user) {
        boolean loggedIn = true;

        while (loggedIn) {
            int unread = management.getUnreadNotificationCount(user.getUserId());
            String notifBadge = unread > 0 ? " [" + unread + " Unread]" : "";

            System.out.println("\n--- STAFF OPERATIONS HUB (Premises #" + currentPremisesId
                    + " | Staff: " + user.getName() + ") ---");
            System.out.println("  [1] View My Assigned Complaints");
            System.out.println("  [2] Start Complaint");
            System.out.println("  [3] Complete Complaint");
            System.out.println("  [4] View Notifications" + notifBadge);
            System.out.println("  [0] Logout");

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1: management.displayStaffComplaints(currentPremisesId, user.getUserId()); break;
                case 2:
                    int startId = readInt("Enter Complaint ID: ");
                    management.startComplaint(startId, user.getUserId(), currentPremisesId);
                    break;
                case 3:
                    int completeId = readInt("Enter Complaint ID: ");
                    management.completeComplaint(completeId, user.getUserId(), currentPremisesId);
                    break;
                case 4: notificationsMenu(user); break;
                case 0:
                    loggedIn = false;
                    currentUser = null;
                    System.out.println("[OK] Logged out successfully.");
                    break;
                default:
                    System.out.println("[WARN] Invalid choice!");
            }
        }
    }

    // ==================================================
    // SHARED NOTIFICATIONS CENTER BY ARNAV GARG
    // ==================================================

    static void notificationsMenu(User user) {
        boolean back = false;
        while (!back) {
            int unread = management.getUnreadNotificationCount(user.getUserId());
            System.out.println("\n--- NOTIFICATION CENTER (" + user.getName() + " | Unread: " + unread + ") ---");
            System.out.println("  [1] View Unread Notifications (" + unread + ")");
            System.out.println("  [2] View All Notifications");
            System.out.println("  [3] Mark Notification as Read");
            System.out.println("  [4] Mark All Notifications as Read");
            System.out.println("  [0] Back to Dashboard");

            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1: management.displayNotifications(user.getUserId(), true); break;
                case 2: management.displayNotifications(user.getUserId(), false); break;
                case 3:
                    int notifId = readInt("Enter Notification ID to mark as read: ");
                    management.markNotificationAsRead(notifId, user.getUserId());
                    break;
                case 4: management.markAllNotificationsAsRead(user.getUserId()); break;
                case 0: back = true; break;
                default: System.out.println("[WARN] Invalid choice!");
            }
        }
    }

    // ==================================================
    // SAFE INPUT HELPERS
    // ==================================================

    static int readInt(String prompt) {
        while (true) {
            System.out.print("  > " + prompt);
            String line = sc.nextLine().trim();
            try {
                return Integer.parseInt(line);
            } catch (NumberFormatException e) {
                System.out.println("[WARN] Please enter a valid whole number.");
            }
        }
    }

    static double readDouble(String prompt) {
        while (true) {
            System.out.print("  > " + prompt);
            String line = sc.nextLine().trim();
            try {
                return Double.parseDouble(line);
            } catch (NumberFormatException e) {
                System.out.println("[WARN] Please enter a valid numeric value.");
            }
        }
    }

    static String readNonEmptyLine(String prompt) {
        while (true) {
            System.out.print("  > " + prompt);
            String line = sc.nextLine().trim();
            if (!line.isEmpty()) {
                return line;
            }
            System.out.println("[WARN] Input cannot be empty. Please try again.");
        }
    }

    static String readValidEmail(String prompt) {
        while (true) {
            String email = readNonEmptyLine(prompt);
            if (Management.isValidEmail(email)) {
                return email;
            }
            System.out.println("[WARN] " + Management.EMAIL_RULE_MSG);
        }
    }
}
