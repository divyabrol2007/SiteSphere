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
            System.out.println("[OK] Room added successfully!");
        }
    }

    // Remove room
    public void removeRoom(int roomId) {

        boolean removed = rooms.removeIf(
            room -> room.getRoomId() == roomId
        );

        if (removed) {
            System.out.println("[OK] Room removed successfully!");
        } else {
            System.err.println("[ERR] Room not found!");
        }
    }

    // Display all rooms
    public void displayRooms() {

        System.out.println("\n--- ROOM DIRECTORY ---");

        if (rooms.isEmpty()) {
            System.out.println("[WARN] No rooms registered.");
            return;
        }

        for (Room room : rooms) {
            room.displayRoomDetails();
        }
    }

    // Display premises
    public void displayPremisesDetails() {

        System.out.println("\n--- PREMISES PROFILE ---");
        System.out.println("  Premises ID : " + premisesId);
        System.out.println("  Name        : " + premisesName);
        System.out.println("  Address     : " + address);
        System.out.println("  Category    : " + category);
        System.out.println("  Total Rooms : " + rooms.size());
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
    private Integer occupantId;
    private String occupantName;

    public Room(int roomId, String roomNumber,
                String roomType, int capacity) {
        this(roomId, roomNumber, roomType, capacity, null, null);
    }

    public Room(int roomId, String roomNumber,
                String roomType, int capacity,
                Integer occupantId, String occupantName) {

        this.roomId = roomId;
        this.roomNumber = roomNumber;
        this.roomType = roomType;
        this.capacity = capacity;
        this.occupantId = occupantId;
        this.occupantName = occupantName;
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

    public Integer getOccupantId() {
        return occupantId;
    }

    public String getOccupantName() {
        return occupantName;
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
        String occLabel = (occupantName != null && !occupantName.isBlank())
                ? "Occupant: " + occupantName
                : "Vacant";
        return String.format("  %-10s | Room %-10s | Type: %-16s | Capacity: %d (Single Seat) | %s",
                "#" + roomId, roomNumber, roomType, capacity, occLabel);
    }

    @Override
    public String toString() {
        return toDisplayCard();
    }
}