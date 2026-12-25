package items.weapons;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Terminator: arrow and Salvation damage by Power level, before Strength")
class TerminatorDamageTest {

	@Test
	@DisplayName("arrow: 2.5 base, +0.25 per Power level, VII rounds to +2")
	void arrow() {
		assertEquals(2.5, Terminator.arrowDamage(0, false));
		assertEquals(2.5, Terminator.arrowDamage(-1, false));
		assertEquals(3.75, Terminator.arrowDamage(5, false));
		assertEquals(4.0, Terminator.arrowDamage(6, false));
		assertEquals(4.5, Terminator.arrowDamage(7, false));
	}

	@Test
	@DisplayName("Salvation: 4 base, +0.5 per Power level, VII rounds to +4")
	void salvation() {
		assertEquals(4.0, Terminator.salvationDamage(0, false));
		assertEquals(6.5, Terminator.salvationDamage(5, false));
		assertEquals(7.0, Terminator.salvationDamage(6, false));
		assertEquals(8.0, Terminator.salvationDamage(7, false));
	}

	@Test
	@DisplayName("fragged: 2.75 arrow and 4.5 Salvation base, same Power scaling")
	void fragged() {
		assertEquals(2.75, Terminator.arrowDamage(0, true));
		assertEquals(4.75, Terminator.arrowDamage(7, true));
		assertEquals(4.5, Terminator.salvationDamage(0, true));
		assertEquals(8.5, Terminator.salvationDamage(7, true));
	}

	@Test
	@DisplayName("both rise with Power, and the beam always beats one arrow")
	void monotonic() {
		for(boolean fragged : new boolean[]{false, true}) {
			for(int power = 1; power <= 7; power++) {
				assertTrue(Terminator.arrowDamage(power, fragged) > Terminator.arrowDamage(power - 1, fragged), "arrow at " + power);
				assertTrue(Terminator.salvationDamage(power, fragged) > Terminator.salvationDamage(power - 1, fragged), "salvation at " + power);
				assertTrue(Terminator.salvationDamage(power, fragged) > Terminator.arrowDamage(power, fragged), "at " + power);
			}
		}
	}
}
