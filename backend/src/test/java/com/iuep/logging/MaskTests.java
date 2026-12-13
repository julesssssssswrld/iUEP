package com.iuep.logging;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MaskTests {

    @Test
    void emailAddressesKeepOnlyTheirFirstLetterAndDomain() {
        assertThat(Mask.emails("to Jules.Ian+x@gmail.com and a@uep.edu.ph"))
                .isEqualTo("to J***@gmail.com and a***@uep.edu.ph");
    }

    @Test
    void maskingTwiceChangesNothing() {
        String once = Mask.emails("jules@gmail.com");
        assertThat(Mask.emails(once)).isEqualTo(once);
    }

    @Test
    void studentIdsLoseTheirLastTwoDigits() {
        assertThat(Mask.ids("/api/users/240475 240475_photo_1765600000000.jpg"))
                .isEqualTo("/api/users/2404** 2404**_photo_1765600000000.jpg");
    }

    @Test
    void addressesLoseTheHostPart() {
        assertThat(Mask.ip("192.168.1.24")).isEqualTo("192.168.1.***");
        assertThat(Mask.ip("2001:db8::1")).isEqualTo("2001:db8:***");
        assertThat(Mask.ip("unknown")).isEqualTo("***");
    }
}
