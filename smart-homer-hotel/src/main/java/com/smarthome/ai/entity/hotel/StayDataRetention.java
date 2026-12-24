package com.smarthome.ai.entity.hotel;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("stay_data_retention")
public class StayDataRetention {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long hotelId;
    private Long guestId;
    private Long stayId;
    private LocalDateTime rawRetentionUntil;
    private String status;
    private Long processedBy;
    private LocalDateTime processedAt;
    private String note;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getHotelId() { return hotelId; }
    public void setHotelId(Long hotelId) { this.hotelId = hotelId; }
    public Long getGuestId() { return guestId; }
    public void setGuestId(Long guestId) { this.guestId = guestId; }
    public Long getStayId() { return stayId; }
    public void setStayId(Long stayId) { this.stayId = stayId; }
    public LocalDateTime getRawRetentionUntil() { return rawRetentionUntil; }
    public void setRawRetentionUntil(LocalDateTime rawRetentionUntil) { this.rawRetentionUntil = rawRetentionUntil; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getProcessedBy() { return processedBy; }
    public void setProcessedBy(Long processedBy) { this.processedBy = processedBy; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
