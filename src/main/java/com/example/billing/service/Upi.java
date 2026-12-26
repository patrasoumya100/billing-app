package com.example.billing.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The UPI QR of a bill: any UPI app that scans it has the shop and the amount filled in. It is drawn
 * here, without internet; whether the money arrived is for the shop to check.
 */
public final class Upi {

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9.-]+");

    private Upi() {
    }

    /** The UPI ID as typed in Setup; blank means no QR. */
    public static String read(String typed) {
        String id = typed == null ? "" : typed.trim();
        if (!id.isEmpty() && (id.length() > 100 || !ID.matcher(id).matches())) {
            throw new IllegalArgumentException("That UPI ID does not look right. It is like shopname@bank.");
        }
        return id.isEmpty() ? null : id;
    }

    static String link(String id, String shop, BigDecimal amount) {
        return "upi://pay?pa=" + id + "&pn=" + URLEncoder.encode(shop, StandardCharsets.UTF_8).replace("+", "%20")
                + "&am=" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString() + "&cu=INR";
    }

    /** The QR as an SVG picture, or null when there is no UPI ID or nothing to pay. */
    public static String qr(String id, String shop, BigDecimal amount) {
        if (id == null || id.isEmpty() || amount == null || amount.signum() <= 0) {
            return null;
        }
        try {
            BitMatrix dots = new QRCodeWriter().encode(link(id, shop, amount), BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.MARGIN, 2, EncodeHintType.CHARACTER_SET, "UTF-8"));
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < dots.getHeight(); y++) {
                for (int x = 0; x < dots.getWidth(); x++) {
                    if (dots.get(x, y)) {
                        path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                    }
                }
            }
            return "<svg xmlns=\"http://www.w3.org/2000/svg\" class=\"upi-qr\" style=\"max-width:100%\" width=\"120\" height=\"120\" viewBox=\"0 0 "
                    + dots.getWidth() + " " + dots.getHeight() + "\" shape-rendering=\"crispEdges\">"
                    + "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path d=\"" + path + "\" fill=\"#000\"/></svg>";
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
