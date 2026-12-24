package com.smarthome.ai.entity.preference;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("guest_insight_candidate")
public class GuestInsightCandidate {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long hotelId;
    private Long guestId;
    private Long stayId;
    private String category;
    private String content;
    private String canonicalKey;
    private Long duplicateOf;
    private BigDecimal duplicateScore;
    private String duplicateStatus;
    private String duplicateReason;
    private String duplicateRelation;
    private BigDecimal confidence;
    private String sensitivity;
    private String evidenceJson;
    private String sourceType;
    private String sourceMessageIds;
    private String status;
    private Integer guestConfirmed;
    private LocalDateTime guestConfirmedAt;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private String reviewNote;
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
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getCanonicalKey() { return canonicalKey; }
    public void setCanonicalKey(String canonicalKey) { this.canonicalKey = canonicalKey; }
    public Long getDuplicateOf() { return duplicateOf; }
    public void setDuplicateOf(Long duplicateOf) { this.duplicateOf = duplicateOf; }
    public BigDecimal getDuplicateScore() { return duplicateScore; }
    public void setDuplicateScore(BigDecimal duplicateScore) { this.duplicateScore = duplicateScore; }
    public String getDuplicateStatus() { return duplicateStatus; }
    public void setDuplicateStatus(String duplicateStatus) { this.duplicateStatus = duplicateStatus; }
    public String getDuplicateReason() { return duplicateReason; }
    public void setDuplicateReason(String duplicateReason) { this.duplicateReason = duplicateReason; }
    public String getDuplicateRelation() { return duplicateRelation; }
    public void setDuplicateRelation(String duplicateRelation) { this.duplicateRelation = duplicateRelation; }
    public BigDecimal getConfidence() { return confidence; }
    public void setConfidence(BigDecimal confidence) { this.confidence = confidence; }
    public String getSensitivity() { return sensitivity; }
    public void setSensitivity(String sensitivity) { this.sensitivity = sensitivity; }
    public String getEvidenceJson() { return evidenceJson; }
    public void setEvidenceJson(String evidenceJson) { this.evidenceJson = evidenceJson; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public String getSourceMessageIds() { return sourceMessageIds; }
    public void setSourceMessageIds(String sourceMessageIds) { this.sourceMessageIds = sourceMessageIds; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getGuestConfirmed() { return guestConfirmed; }
    public void setGuestConfirmed(Integer guestConfirmed) { this.guestConfirmed = guestConfirmed; }
    public LocalDateTime getGuestConfirmedAt() { return guestConfirmedAt; }
    public void setGuestConfirmedAt(LocalDateTime guestConfirmedAt) { this.guestConfirmedAt = guestConfirmedAt; }
    public Long getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
