package help;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;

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
import java.util.function.BooleanSupplier;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Logger;

public final class HelpContent {
	private HelpContent() {}

	public static final int FIRST_SLOT = 9;
	public static final int LAST_SLOT = 35;
	public static final int MAX_RELATED = 9;

	public record Entry(int page, int slot, Material item, String title, List<String> text, boolean locked) {}

	private record Content(List<Entry> entries, List<String> related, int pages) {}

	private record Leaf(HelpPage page, String path, BooleanSupplier visible) {}

	private static final Content EMPTY = new Content(List.of(), List.of(), 1);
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
			for (String id : entry.getValue().related()) {
				if (!BY_ID.containsKey(id)) log.warning("Help: \"" + page.title() + "\" links to unknown page \"" + id + "\".");
			}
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
				log.warning("Help: " + where + " is outside rows 2-4 (slots " + FIRST_SLOT + "-" + LAST_SLOT + ") or before page 1.");
				continue;
			}
			if (!used.add(page + ":" + slot)) {
				log.warning("Help: " + where + " reuses slot " + slot + " on page " + page + ".");
				continue;
			}
			Material item = Material.PAPER;
			if (map.get("item") instanceof String name) {
				Material match = Material.matchMaterial(name);
				if (match == null || !match.isItem()) log.warning("Help: " + where + " has unknown item \"" + name + "\"; using paper.");
				else item = match;
			}
			String title = map.get("title") instanceof String s ? s : "";
			List<String> text = new ArrayList<>();
			if (map.get("text") instanceof List<?> lines) for (Object line : lines) text.add(line == null ? "" : line.toString());
			else if (map.get("text") instanceof String line) text.add(line);
			boolean locked = Boolean.TRUE.equals(map.get("locked"));
			entries.add(new Entry(page, slot, item, title, List.copyOf(text), locked));
			pages = Math.max(pages, page);
		}
		List<String> related = yml.getStringList("related");
		if (related.size() > MAX_RELATED) log.warning("Help: " + resource + " has more than " + MAX_RELATED + " related pages; extras are hidden.");
		return new Content(List.copyOf(entries), List.copyOf(related), pages);
	}

	static List<Entry> entries(HelpPage page, int pageIndex) {
		return CONTENT.getOrDefault(page, EMPTY).entries().stream().filter(e -> e.page() == pageIndex + 1).toList();
	}

	static int pages(HelpPage page) {
		return CONTENT.getOrDefault(page, EMPTY).pages();
	}

	static List<HelpPage> related(HelpPage page) {
		List<HelpPage> out = new ArrayList<>();
		for (String id : CONTENT.getOrDefault(page, EMPTY).related()) {
			Leaf leaf = BY_ID.get(id);
			if (leaf != null && leaf.visible().getAsBoolean() && out.size() < MAX_RELATED) out.add(leaf.page());
		}
		return out;
	}
}
