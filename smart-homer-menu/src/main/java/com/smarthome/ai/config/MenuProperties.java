package com.smarthome.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "menu")
public class MenuProperties {

    private String imageDir = "data/uploads/menu";
    private long maxImageSizeMb = 5;
    private String imageStyle = "hotel fine dining food photography";
    private int imageConcurrency = 2;

    public String getImageDir() {
        return imageDir;
    }

    public void setImageDir(String imageDir) {
        this.imageDir = imageDir;
    }

    public long getMaxImageSizeMb() {
        return maxImageSizeMb;
    }

    public void setMaxImageSizeMb(long maxImageSizeMb) {
        this.maxImageSizeMb = maxImageSizeMb;
    }

    public String getImageStyle() {
        return imageStyle;
    }

    public void setImageStyle(String imageStyle) {
        this.imageStyle = imageStyle;
    }

    public int getImageConcurrency() {
        return imageConcurrency;
    }

    public void setImageConcurrency(int imageConcurrency) {
        this.imageConcurrency = imageConcurrency;
    }
}
