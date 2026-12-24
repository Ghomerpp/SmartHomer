package com.smarthome.ai.entity.hotel;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("guest")
public class Guest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long hotelId;
    private String memberNo;
    private String idCardHash;
    private byte[] idCardEncrypted;
    private String idCardLast4;
    private String phoneHash;
    private String displayName;
    private byte[] phoneEncrypted;
    private LocalDate birthday;
    private String gender;
    private Integer consentStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getHotelId() { return hotelId; }
    public void setHotelId(Long hotelId) { this.hotelId = hotelId; }
    public String getMemberNo() { return memberNo; }
    public void setMemberNo(String memberNo) { this.memberNo = memberNo; }
    public String getIdCardHash() { return idCardHash; }
    public void setIdCardHash(String idCardHash) { this.idCardHash = idCardHash; }
    public byte[] getIdCardEncrypted() { return idCardEncrypted; }
    public void setIdCardEncrypted(byte[] idCardEncrypted) { this.idCardEncrypted = idCardEncrypted; }
    public String getIdCardLast4() { return idCardLast4; }
    public void setIdCardLast4(String idCardLast4) { this.idCardLast4 = idCardLast4; }
    public String getPhoneHash() { return phoneHash; }
    public void setPhoneHash(String phoneHash) { this.phoneHash = phoneHash; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public byte[] getPhoneEncrypted() { return phoneEncrypted; }
    public void setPhoneEncrypted(byte[] phoneEncrypted) { this.phoneEncrypted = phoneEncrypted; }
    public LocalDate getBirthday() { return birthday; }
    public void setBirthday(LocalDate birthday) { this.birthday = birthday; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public Integer getConsentStatus() { return consentStatus; }
    public void setConsentStatus(Integer consentStatus) { this.consentStatus = consentStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
