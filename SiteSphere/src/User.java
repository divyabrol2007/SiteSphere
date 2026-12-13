abstract class User {

    private int userId;
    private String name;
    private String email;
    private String password;
    private String role;

    public User(int userId, String name, String email,
                String password, String role) {

        this.userId = userId;
        this.name = name;
        this.email = email;
        this.password = password;
        this.role = role;
    }

    // Getters

    public int getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPassword() {
        return password;
    }

    public String getRole() {
        return role;
    }

    // Common user information

    public void displayBasicDetails() {
        ConsoleUI.kv("User ID", String.valueOf(userId));
        ConsoleUI.kv("Name", name);
        ConsoleUI.kv("Email", email);
        ConsoleUI.kv("Role", role);
    }

    // Abstraction
    public abstract void displayDetails();
}


// ================= ADMIN =================

class Admin extends User {

    public Admin(int userId, String name, String email,
                 String password) {

        super(userId, name, email, password, "Admin");
    }

    @Override
    public void displayDetails() {
        ConsoleUI.printSection("ADMIN PROFILE");
        displayBasicDetails();
    }
}


// ================= STAFF =================

class Staff extends User {

    private String department;
    private int experienceYears;
    private String availability;
    private double averageRating;
    private int totalReviews;

    // Constructor with default staff details
public Staff(int userId, String name, String email,
             String password, String department,
             int experienceYears) {

    this(userId, name, email, password, department,
         experienceYears, "Available", 0.0, 0);
}


// Constructor with details retrieved from the database
public Staff(int userId, String name, String email,
             String password, String department,
             int experienceYears, String availability,
             double averageRating, int totalReviews) {

    super(userId, name, email, password, "Staff");

    this.department = department;
    this.experienceYears = experienceYears;
    this.availability = availability;
    this.averageRating = averageRating;
    this.totalReviews = totalReviews;
}

    // Getters

    public String getDepartment() {
        return department;
    }

    public int getExperienceYears() {
        return experienceYears;
    }

    public String getAvailability() {
        return availability;
    }

    public double getAverageRating() {
        return averageRating;
    }

    public int getTotalReviews() {
        return totalReviews;
    }

    // Update availability

    public void setAvailability(String availability) {
        this.availability = availability;
    }

    // Update staff rating

    public void updateRating(double newRating) {

        double totalRating = averageRating * totalReviews;

        totalRating += newRating;
        totalReviews++;

        averageRating = totalRating / totalReviews;
    }

    @Override
    public void displayDetails() {

        ConsoleUI.printSection("STAFF PROFILE");

        displayBasicDetails();

        ConsoleUI.kv("Department", department);
        ConsoleUI.kv("Experience", experienceYears + " years");
        ConsoleUI.kv("Availability", ConsoleUI.formatAvailability(availability));
        ConsoleUI.kv("Average Rating", String.format("%.2f / 5.00", averageRating));
        ConsoleUI.kv("Total Reviews", String.valueOf(totalReviews));
    }
}


// ================= OCCUPANT =================
class Occupant extends User {

    public Occupant(int userId, String name,
                    String email, String password) {

        super(userId, name, email, password, "Occupant");
    }

    @Override
    public void displayDetails() {

        ConsoleUI.printSection("OCCUPANT PROFILE");
        ConsoleUI.kv("Occupant ID", String.valueOf(getUserId()));
        ConsoleUI.kv("Name", getName());
        ConsoleUI.kv("Email", getEmail());
        ConsoleUI.kv("Role", getRole());
    }
}