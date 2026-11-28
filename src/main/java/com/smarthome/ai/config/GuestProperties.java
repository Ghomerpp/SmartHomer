package com.smarthome.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "guest")
public class GuestProperties {

    private int rawRetentionDays = 7;
    private int extractMinNights = 2;
    private String idCardPepper = "";
    private String phonePepper = "";
    private boolean extractionEnabled = true;
    private double extractTemperature = 0.0;
    private int extractMaxMessages = 100;
    private int extractMaxChars = 12000;
    private int extractMaxAttempts = 3;
    private boolean dedupEnabled = true;
    private double dedupSuspectThreshold = 0.85;
    private int dedupMaxPreferences = 50;
    private boolean dedupConfirmEnabled = true;

    public int getRawRetentionDays() {
        return rawRetentionDays;
    }

    public void setRawRetentionDays(int rawRetentionDays) {
        this.rawRetentionDays = rawRetentionDays;
    }

    public int getExtractMinNights() {
        return extractMinNights;
    }

    public void setExtractMinNights(int extractMinNights) {
        this.extractMinNights = extractMinNights;
    }

    public boolean isExtractionEnabled() {
        return extractionEnabled;
    }

    public void setExtractionEnabled(boolean extractionEnabled) {
        this.extractionEnabled = extractionEnabled;
    }

    public double getExtractTemperature() {
        return extractTemperature;
    }

    public void setExtractTemperature(double extractTemperature) {
        this.extractTemperature = extractTemperature;
    }

    public int getExtractMaxMessages() {
        return extractMaxMessages;
    }

    public void setExtractMaxMessages(int extractMaxMessages) {
        this.extractMaxMessages = extractMaxMessages;
    }

    public int getExtractMaxChars() {
        return extractMaxChars;
    }

    public void setExtractMaxChars(int extractMaxChars) {
        this.extractMaxChars = extractMaxChars;
    }

    public int getExtractMaxAttempts() {
        return extractMaxAttempts;
    }

    public void setExtractMaxAttempts(int extractMaxAttempts) {
        this.extractMaxAttempts = extractMaxAttempts;
    }

    public boolean isDedupEnabled() {
        return dedupEnabled;
    }

    public void setDedupEnabled(boolean dedupEnabled) {
        this.dedupEnabled = dedupEnabled;
    }

    public double getDedupSuspectThreshold() {
        return dedupSuspectThreshold;
    }

    public void setDedupSuspectThreshold(double dedupSuspectThreshold) {
        this.dedupSuspectThreshold = dedupSuspectThreshold;
    }

    public int getDedupMaxPreferences() {
        return dedupMaxPreferences;
    }

    public void setDedupMaxPreferences(int dedupMaxPreferences) {
        this.dedupMaxPreferences = dedupMaxPreferences;
    }

    public boolean isDedupConfirmEnabled() {
        return dedupConfirmEnabled;
    }

    public void setDedupConfirmEnabled(boolean dedupConfirmEnabled) {
        this.dedupConfirmEnabled = dedupConfirmEnabled;
    }

    public String getIdCardPepper() {
        return idCardPepper;
    }

    public void setIdCardPepper(String idCardPepper) {
        this.idCardPepper = idCardPepper;
    }

    public String getPhonePepper() {
        return phonePepper;
    }

    public void setPhonePepper(String phonePepper) {
        this.phonePepper = phonePepper;
    }
}
