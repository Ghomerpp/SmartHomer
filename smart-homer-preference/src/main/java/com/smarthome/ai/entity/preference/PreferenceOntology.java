package com.smarthome.ai.entity.preference;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("preference_ontology")
public class PreferenceOntology {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String childTerm;
    private String parentTerm;
    private Integer status;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getChildTerm() { return childTerm; }
    public void setChildTerm(String childTerm) { this.childTerm = childTerm; }
    public String getParentTerm() { return parentTerm; }
    public void setParentTerm(String parentTerm) { this.parentTerm = parentTerm; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
