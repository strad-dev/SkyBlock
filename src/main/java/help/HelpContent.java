package help;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import javax.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

public final class HelpContent {
	private HelpContent() {}

	public static final int FIRST_SLOT = 9;
	public static final int LAST_SLOT = 44;

	public record Entry(int page, int slot, Material item, @Nullable String iconPage, String title, List<String> text, boolean locked, @Nullable String link, boolean stats) {}

	private record Content(List<Entry> entries, int pages) {}

	private record Leaf(HelpPage page, String path, BooleanSupplier visible) {}

	private static final Content EMPTY = new Content(List.of(), 1);
	private static final Map<HelpPage, Content> CONTENT = new IdentityHashMap<>();
	private static final Map<String, Leaf> BY_ID = new HashMap<>();

	public static void load(misc.Plugin plugin) {
		Logger log = plugin.getLogger();
		CONTENT.clear();
		BY_ID.clear();
		index(HelpTree.ROOT, "", () -> true, log);

		Set<String> expected = new HashSet<>();
		for (Leaf leaf : BY_ID.values()) {
			String resource = "help/" + leaf.path() + ".yml";
			expected.add(resource);
			try (InputStream in = plugin.getResource(resource)) {
				if (in == null) continue;
				YamlConfiguration yml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
				CONTENT.put(leaf.page(), parse(resource, yml, log));
			} catch (IOException e) {
				log.warning("Help: couldn't read " + resource + ": " + e.getMessage());
			}
		}

		for (Map.Entry<HelpPage, Content> entry : CONTENT.entrySet()) {
			HelpPage page = entry.getKey();
			if (page.advancement() == null && entry.getValue().entries().stream().anyMatch(Entry::locked)) {
				log.warning("Help: \"" + page.title() + "\" has locked entries but no advancement; they are always shown.");
			}
		}

		try (JarFile jar = new JarFile(new java.io.File(misc.Plugin.class.getProtectionDomain().getCodeSource().getLocation().toURI()))) {
			for (JarEntry entry : java.util.Collections.list(jar.entries())) {
				String name = entry.getName();
				if (name.startsWith("help/") && name.endsWith(".yml") && !expected.contains(name)) {
					log.warning("Help: " + name + " matches no page in HelpTree.");
				}
			}
		} catch (IOException | SecurityException | java.net.URISyntaxException e) {
			log.warning("Help: couldn't list help files: " + e.getMessage());
		}
	}

	public static String id(String title) {
		return title.toLowerCase().replace("'", "").replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
	}

	private static void index(HelpPage page, String path, BooleanSupplier parentVisible, Logger log) {
		BooleanSupplier visible = () -> parentVisible.getAsBoolean() && page.visible().getAsBoolean();
		if (page.isLeaf()) {
			String id = id(page.title());
			if (BY_ID.put(id, new Leaf(page, path + id, visible)) != null) {
				log.warning("Help: two pages have the id \"" + id + "\"; links go to the last one.");
			}
			return;
		}
		String childPath = page == HelpTree.ROOT ? "" : path + id(page.title()) + "/";
		for (HelpPage child : page.children()) index(child, childPath, visible, log);
	}

	private static Content parse(String resource, YamlConfiguration yml, Logger log) {
		List<Entry> entries = new ArrayList<>();
		Set<String> used = new HashSet<>();
		int pages = 1;
		int n = 0;
		for (Map<?, ?> map : yml.getMapList("entries")) {
			n++;
			String where = resource + " entry " + n;
			int page = map.get("page") instanceof Number num ? num.intValue() : 1;
			if (!(map.get("slot") instanceof Number slotNum)) {
				log.warning("Help: " + where + " has no slot.");
				continue;
			}
			int slot = slotNum.intValue();
			if (slot < FIRST_SLOT || slot > LAST_SLOT || page < 1) {
				log.warning("Help: " + where + " is outside rows 2-5 (slots " + FIRST_SLOT + "-" + LAST_SLOT + ") or before page 1.");
				continue;
			}
			if (!used.add(page + ":" + slot)) {
				log.warning("Help: " + where + " reuses slot " + slot + " on page " + page + ".");
				continue;
			}
			Material item = Material.PAPER;
			String iconPage = null;
			if (map.get("item") instanceof String name) {
				if (name.startsWith("page:")) {
					iconPage = name.substring(5);
					if (!BY_ID.containsKey(iconPage)) {
						log.warning("Help: " + where + " uses the icon of unknown page \"" + iconPage + "\"; using paper.");
						iconPage = null;
					}
				} else {
					Material match = Material.matchMaterial(name);
					if (match == null || !match.isItem()) log.warning("Help: " + where + " has unknown item \"" + name + "\"; using paper.");
					else item = match;
				}
			}
			String title = map.get("title") instanceof String s ? s : "";
			List<String> text = new ArrayList<>();
			if (map.get("text") instanceof List<?> lines) for (Object line : lines) text.add(line == null ? "" : line.toString());
			else if (map.get("text") instanceof String line) text.add(line);
			boolean locked = Boolean.TRUE.equals(map.get("locked"));
			String link = map.get("link") instanceof String l ? l : null;
			if (link != null && !BY_ID.containsKey(link)) {
				log.warning("Help: " + where + " links to unknown page \"" + link + "\".");
				link = null;
			}
			if (link != null && !map.containsKey("item")) iconPage = link;
			entries.add(new Entry(page, slot, item, iconPage, title, List.copyOf(text), locked, link, Boolean.TRUE.equals(map.get("stats"))));
			pages = Math.max(pages, page);
		}
		return new Content(List.copyOf(entries), pages);
	}

	static List<Entry> entries(HelpPage page, int pageIndex) {
		return CONTENT.getOrDefault(page, EMPTY).entries().stream().filter(e -> e.page() == pageIndex + 1).toList();
	}

	@Nullable
	static HelpPage link(Entry entry) {
		Leaf leaf = entry.link() == null ? null : BY_ID.get(entry.link());
		return leaf != null && leaf.visible().getAsBoolean() ? leaf.page() : null;
	}

	static String fallbackTitle(Entry entry) {
		String id = entry.link() != null ? entry.link() : entry.iconPage();
		Leaf leaf = id == null ? null : BY_ID.get(id);
		return leaf == null ? "" : leaf.page().title();
	}

	static ItemStack icon(Entry entry, Player player) {
		Leaf leaf = entry.iconPage() == null ? null : BY_ID.get(entry.iconPage());
		return leaf == null ? new ItemStack(entry.item()) : leaf.page().icon().apply(player).clone();
	}

	static int pages(HelpPage page) {
		return CONTENT.getOrDefault(page, EMPTY).pages();
	}

}
