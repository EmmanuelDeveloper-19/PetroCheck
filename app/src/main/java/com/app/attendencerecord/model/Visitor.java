package com.app.attendencerecord.model;

public class Visitor {
    public long id;
    public String name;
    public String phone;       // opcional
    public String email;       // opcional
    public String photoPath;   // ruta en el dispositivo, opcional
    public String qrToken;
    public String status;      // "active" | "inactive"
    public long registeredBy;
    public Long visitorTypeId;
    public String visitorTypeName;
    public String createdAt;

    public boolean isActive() { return "active".equals(status); }
}