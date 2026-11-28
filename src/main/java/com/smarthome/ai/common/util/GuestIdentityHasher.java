package com.smarthome.ai.common.util;

import com.smarthome.ai.config.GuestProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
public class GuestIdentityHasher {

    private final String idCardPepper;
    private final String phonePepper;

    public GuestIdentityHasher(GuestProperties properties) {
        this.idCardPepper = properties.getIdCardPepper() == null ? "" : properties.getIdCardPepper();
        String configuredPhonePepper = properties.getPhonePepper();
        this.phonePepper = StringUtils.hasText(configuredPhonePepper)
                ? configuredPhonePepper : this.idCardPepper;
    }

    public String hash(String idCard) {
        if (!StringUtils.hasText(idCard)) {
            return null;
        }
        return sha256(idCardPepper, normalize(idCard));
    }

    public String hashPhone(String phone) {
        if (!StringUtils.hasText(phone)) {
            return null;
        }
        return sha256(phonePepper, normalizePhone(phone));
    }

    public boolean isValidIdCard(String idCard) {
        String value = normalize(idCard);
        if (value.length() < 17 || value.length() > 18) {
            return false;
        }
        if (!value.substring(0, 17).matches("\\d{17}")) {
            return false;
        }
        if (value.length() == 17) {
            return true;
        }
        char last = value.charAt(17);
        return Character.isDigit(last) || last == 'X';
    }

    public boolean isValidPhone(String phone) {
        return StringUtils.hasText(phone) && normalizePhone(phone).matches("1\\d{10}");
    }

    public String normalizePhone(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    private String sha256(String pepper, String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(
                    (pepper + value).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public String last4(String idCard) {
        if (!StringUtils.hasText(idCard)) {
            return null;
        }
        String value = normalize(idCard);
        return value.length() <= 4 ? value : value.substring(value.length() - 4);
    }

    public String normalize(String idCard) {
        return idCard == null ? "" : idCard.replaceAll("\\s+", "").toUpperCase();
    }
}
