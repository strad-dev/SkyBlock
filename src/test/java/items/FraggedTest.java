package items;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Fragged: lore id prefix and the name's mark")
class FraggedTest {

	@Test
	@DisplayName("fragged_ goes before the last segment, and comes back off")
	void ids() {
		assertEquals("skyblock/combat/fragged_terminator", Fragged.id("skyblock/combat/terminator", true));
		assertEquals("skyblock/combat/terminator", Fragged.id("skyblock/combat/terminator", false));
		assertEquals("skyblock/combat/fragged_terminator", Fragged.id("skyblock/combat/fragged_terminator", true));
		assertTrue(Fragged.is("skyblock/combat/fragged_scylla"));
		assertFalse(Fragged.is("skyblock/combat/scylla"));
		assertFalse(Fragged.is(""));
		assertEquals("skyblock/combat/scylla", Fragged.base("skyblock/combat/fragged_scylla"));
		assertEquals("skyblock/combat/scylla", Fragged.base("skyblock/combat/scylla"));
	}

	@Test
	@DisplayName("only the endgame items frag")
	void fraggable() {
		assertTrue(Fragged.fraggable("skyblock/combat/scylla"));
		assertTrue(Fragged.fraggable("skyblock/combat/fragged_maxor_boots"));
		assertFalse(Fragged.fraggable("skyblock/combat/wand_of_restoration"));
		assertFalse(Fragged.fraggable("skyblock/manhunt/hyperion"));
	}

	@Test
	@DisplayName("the mark sits after the colour tags, so it takes the name's colour")
	void names() {
		assertEquals("<light_purple>⚚ Hyperion", Fragged.name("<light_purple>Hyperion", true));
		assertEquals("<light_purple>Hyperion", Fragged.name("<light_purple>Hyperion", false));
		assertEquals("⚚ Plain", Fragged.name("Plain", true));
	}
}
