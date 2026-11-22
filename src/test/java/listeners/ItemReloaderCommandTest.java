package listeners;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ItemReloader.givesItems: commands that need a sweep after")
class ItemReloaderCommandTest {

	@Test
	@DisplayName("give, item, loot and attribute, with or without slash and namespace")
	void giving() {
		assertTrue(ItemReloader.givesItems("/give @a diamond_sword"));
		assertTrue(ItemReloader.givesItems("give Steve diamond_sword"));
		assertTrue(ItemReloader.givesItems("/minecraft:give @s stick"));
		assertTrue(ItemReloader.givesItems("/ITEM replace entity @s weapon.mainhand with iron_sword"));
		assertTrue(ItemReloader.givesItems("loot give @s loot minecraft:chests/end_city_treasure"));
		assertTrue(ItemReloader.givesItems("/attribute @s minecraft:attack_damage base set 5"));
	}

	@Test
	@DisplayName("execute ... run give counts, give as an argument doesn't")
	void execute() {
		assertTrue(ItemReloader.givesItems("/execute as @a at @s run give @s stick"));
		assertTrue(ItemReloader.givesItems("execute if entity @p run minecraft:item replace entity @p armor.head with diamond_helmet"));
		assertFalse(ItemReloader.givesItems("/msg Steve give me that"));
		assertFalse(ItemReloader.givesItems("/tp @s 0 64 0"));
		assertFalse(ItemReloader.givesItems(""));
	}
}
