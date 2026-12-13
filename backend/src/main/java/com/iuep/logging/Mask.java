package com.iuep.logging;

import java.util.regex.Pattern;

/** Hides personal data in text that is written to a log or the audit trail. */
public final class Mask {

    private static final Pattern EMAIL = Pattern.compile(
            "([A-Za-z0-9._%+'-])[A-Za-z0-9._%+'-]*@([A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+)");
    /** A student ID is exactly six digits; longer numbers such as timestamps are left alone. */
    private static final Pattern STUDENT_ID = Pattern.compile("(?<!\\d)(\\d{4})\\d{2}(?!\\d)");

    private Mask() {
    }

    public static String emails(String text) {
        return text == null ? null : EMAIL.matcher(text).replaceAll("$1***@$2");
    }

    public static String ids(String text) {
        return text == null ? null : STUDENT_ID.matcher(text).replaceAll("$1**");
    }

    public static String ip(String address) {
        if (address != null && address.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            return address.substring(0, address.lastIndexOf('.')) + ".***";
        }
        if (address != null && address.matches("[0-9a-fA-F]*:[0-9a-fA-F]*:[0-9a-fA-F:%.]*")) {
            String[] groups = address.split(":", 3);
            return groups[0] + ":" + groups[1] + ":***";
        }
        return "***";
    }
}
