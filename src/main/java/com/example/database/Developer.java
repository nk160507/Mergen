package com.example.database;

public class Developer {
    private int id;
    private String name;
    private String email;
    private int seniorityLevel;
    private boolean isActive;

    public Developer() {}

    public Developer(int id, String name, String email, int seniorityLevel, boolean isActive) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.seniorityLevel = seniorityLevel;
        this.isActive = isActive;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public int getSeniorityLevel() { return seniorityLevel; }
    public void setSeniorityLevel(int seniorityLevel) { this.seniorityLevel = seniorityLevel; }

    public boolean isActive() { return isActive; }
    public void setActive(boolean active) { isActive = active; }

    @Override
    public String toString() {
        return "Developer{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", email='" + email + '\'' +
                ", seniorityLevel=" + seniorityLevel +
                ", isActive=" + isActive +
                '}';
    }
}
