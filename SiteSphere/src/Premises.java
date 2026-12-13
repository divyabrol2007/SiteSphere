import java.util.ArrayList;

// ==========================================================
// DISPLAYABLE CONTRACT FOR GENERIC RENDERING
// ==========================================================

interface Displayable {
    String toDisplayCard();
}

// ==========================================================
// SITESPHERE - PREMISES MANAGEMENT
// Demonstrates:
// 1. Encapsulation
// 2. Composition
// 3. ArrayList
// 4. Constructors and methods
// ==========================================================

public class Premises {

    private int premisesId;
    private String premisesName;
    private String address;
    private String category;

    // Composition: Premises contains multiple Room objects
    private ArrayList<Room> rooms;

    public Premises(int premisesId, String premisesName,
                    String address, String category) {

        this.premisesId = premisesId;
        this.premisesName = premisesName;
        this.address = address;
        this.category = category;

        rooms = new ArrayList<>();
    }

    // Getters
    public int getPremisesId() {
        return premisesId;
    }

    public String getPremisesName() {
        return premisesName;
    }

    public String getAddress() {
        return address;
    }

    public String getCategory() {
        return category;
    }

    public ArrayList<Room> getRooms() {
        return rooms;
    }

    // Setters
    public void setPremisesName(String premisesName) {
        this.premisesName = premisesName;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    // Add room
    public void addRoom(Room room) {

        if (room != null) {
            rooms.add(room);
            ConsoleUI.success("Room added successfully!");
        }
    }

    // Remove room
    public void removeRoom(int roomId) {

        boolean removed = rooms.removeIf(
            room -> room.getRoomId() == roomId
        );

        if (removed) {
            ConsoleUI.success("Room removed successfully!");
        } else {
            ConsoleUI.error("Room not found!");
        }
    }

    // Display all rooms
    public void displayRooms() {

        ConsoleUI.printSection("ROOM DIRECTORY");

        if (rooms.isEmpty()) {
            ConsoleUI.warning("No rooms registered.");
            return;
        }

        for (Room room : rooms) {
            room.displayRoomDetails();
        }
    }

    // Display premises
    public void displayPremisesDetails() {

        ConsoleUI.printSection("PREMISES PROFILE");
        ConsoleUI.kv("Premises ID", String.valueOf(premisesId));
        ConsoleUI.kv("Name", premisesName);
        ConsoleUI.kv("Address", address);
        ConsoleUI.kv("Category", category);
        ConsoleUI.kv("Total Rooms", String.valueOf(rooms.size()));
    }
}


// ==========================================================
// ROOM CLASS
// ==========================================================

class Room implements Displayable {

    private int roomId;
    private String roomNumber;
    private String roomType;
    private int capacity;

    public Room(int roomId, String roomNumber,
                String roomType, int capacity) {

        this.roomId = roomId;
        this.roomNumber = roomNumber;
        this.roomType = roomType;
        this.capacity = capacity;
    }

    // Getters
    public int getRoomId() {
        return roomId;
    }

    public String getRoomNumber() {
        return roomNumber;
    }

    public String getRoomType() {
        return roomType;
    }

    public int getCapacity() {
        return capacity;
    }

    // Setters
    public void setRoomNumber(String roomNumber) {
        this.roomNumber = roomNumber;
    }

    public void setRoomType(String roomType) {
        this.roomType = roomType;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    // Display room details
    public void displayRoomDetails() {
        System.out.println(toDisplayCard());
    }

    @Override
    public String toDisplayCard() {
        return String.format("  %-10s | Room %-10s | Type: %-16s | Capacity: %d",
                "#" + roomId, roomNumber, roomType, capacity);
    }

    @Override
    public String toString() {
        return toDisplayCard();
    }
}