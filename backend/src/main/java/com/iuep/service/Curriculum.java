package com.iuep.service;

import java.util.List;

/** BS Information Technology curriculum (CMO No. 25, s. 2015, SY 2022-2023): subject codes per year and semester. */
public final class Curriculum {

    private Curriculum() {
    }

    public static List<String> bsit(int yearLevel, String semester) {
        return switch (yearLevel * 10 + ("1st Semester".equals(semester) ? 1 : 2)) {
            case 11 -> List.of("PE 1", "Filipino 1", "GE 1", "GE 2", "GE 3", "IT101", "NSTP111", "CC101", "CC102");
            case 12 -> List.of("PE 2", "Filipino 2", "GE 4", "GE 6", "GE 9", "MS101", "NSTP121", "CC103", "HCI101");
            case 21 -> List.of("PE 3", "GE 5", "ITP102", "MS102", "CC104", "HCI102", "PF101", "PT101");
            case 22 -> List.of("PE 4", "GE 7", "GE 8", "CC105", "MMS101", "NET101", "SAD101", "WS101");
            case 31 -> List.of("GE ELEC 1", "IM101", "IPT101", "IT102", "ITS101", "NET102", "SIA101");
            case 32 -> List.of("CAP101", "GE ELEC 2", "SP101", "IAS101", "IPT102", "SIA102");
            case 41 -> List.of("CAP102", "GE ELEC 3", "CC106", "IAS102", "OS101", "SA101");
            case 42 -> List.of("PRAC101");
            default -> List.of();
        };
    }
}
