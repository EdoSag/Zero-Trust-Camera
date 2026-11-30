package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class CardMathTest {
    @Test
    public void englishCard() {
        CardMath.Card c = CardMath.parse(
            "Dana Levi\nSenior Product Manager\nAcme Technologies Ltd.\n"
                + "Tel: +972 3-555-1234\nMobile +972 52 123 4567\nFax 03-555-9999\n"
                + "dana.levi@acme.example.com\nwww.acme.co.il\n");
        assertTrue(c.isCard());
        assertEquals("Dana Levi", c.name);
        assertEquals("Senior Product Manager", c.title);
        assertEquals("Acme Technologies Ltd.", c.company);
        assertEquals(Arrays.asList("+972 3-555-1234", "+972 52 123 4567"), c.phones);
        assertEquals(Arrays.asList("dana.levi@acme.example.com"), c.emails);
        assertEquals("www.acme.co.il", c.website);
    }

    @Test
    public void hebrewCard() {
        CardMath.Card c = CardMath.parse("יוסי כהן\nמנהל מכירות\nכהן ובניו בע\"מ\nנייד: 054-1234567\nyossi@example.co.il");
        assertEquals("יוסי כהן", c.name);
        assertEquals("מנהל מכירות", c.title);
        assertEquals("כהן ובניו בע\"מ", c.company);
        assertEquals(Arrays.asList("054-1234567"), c.phones);
        assertEquals(Arrays.asList("yossi@example.co.il"), c.emails);
    }

    @Test
    public void companyFallsBackToAPlainLine() {
        CardMath.Card c = CardMath.parse("Sam Green\nGreenleaf\nsam@greenleaf.example");
        assertEquals("Sam Green", c.name);
        assertEquals("Greenleaf", c.company);
        assertNull(c.title);
    }

    @Test
    public void ordinaryTextIsNotACard() {
        CardMath.Card c = CardMath.parse("The meeting is on 12 March 2026.\nBring the report.");
        assertFalse(c.isCard());
        assertTrue(CardMath.looksLikeName("Mary-Jane O'Neil"));
        assertFalse(CardMath.looksLikeName("Room 101"));
        assertFalse(CardMath.looksLikeName("Single"));
    }
}
