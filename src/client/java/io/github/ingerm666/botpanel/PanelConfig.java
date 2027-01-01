package io.github.ingerm666.botpanel;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/** Everything the player can edit, stored as readable JSON in config/bot-panel.json. */
public final class PanelConfig {
	/** World key used for every singleplayer world. */
	public static final String SINGLEPLAYER = "singleplayer";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("bot-panel.json");

	/** "zh", "en", or "auto" to follow the game. */
	public String language = "auto";
	public List<Category> categories = new ArrayList<>();
	/** Bot names by world key. */
	public Map<String, List<String>> bots = new LinkedHashMap<>();
	public List<Point> points = new ArrayList<>();
	/** The hauling bots are called haulName1, haulName2, ... */
	public String haulName = "mover";
	public int haulCount = 4;
	/** Creative flying speed in singleplayer, 1 = normal. */
	public double flySpeed = 1;

	public static final class Category {
		public String name = "";
		/** Empty = shown everywhere, "singleplayer", or part of a server address. */
		public String world = "";
		public List<Entry> buttons = new ArrayList<>();

		public Category() {
		}

		public Category(String name, String world, Entry... buttons) {
			this.name = name;
			this.world = world;
			this.buttons.addAll(List.of(buttons));
		}

		public boolean visibleIn(String worldKey) {
			return world.isBlank() || worldKey.contains(world);
		}
	}

	public static final class Entry {
		public String name = "";
		/** Sent in order. Lines starting with "/" are commands, anything else is chat. */
		public List<String> commands = new ArrayList<>();

		public Entry() {
		}

		public Entry(String name, String... commands) {
			this.name = name;
			this.commands.addAll(List.of(commands));
		}
	}

	/** A saved bot: where it stands, where it looks, and what it does. */
	public static final class Point {
		public String name = "";
		public String world = "";
		public String bot = "";
		public String dimension = "minecraft:overworld";
		public double x;
		public double y;
		public double z;
		public float yaw;
		public float pitch;
		public boolean mount;
		/** Done in this order once the bot is in place. See {@link Steps} for the format. */
		public List<String> steps = new ArrayList<>();
		/** Written by 0.1.0, which knew a single action only. Moved into steps when loaded. */
		private String action;
	}

	public List<String> haulers() {
		List<String> names = new ArrayList<>();
		for (int i = 1; i <= haulCount; i++) {
			names.add(haulName + i);
		}
		return names;
	}

	public List<String> botsIn(String worldKey) {
		return bots.computeIfAbsent(worldKey, key -> new ArrayList<>());
	}

	/** Loads the file. A broken file is reported to the caller and never overwritten. */
	public static PanelConfig load() throws IOException {
		if (Files.notExists(FILE)) {
			PanelConfig config = defaults();
			config.save();
			return config;
		}

		try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
			PanelConfig config = GSON.fromJson(reader, PanelConfig.class);
			if (config == null) {
				throw new IOException("bot-panel.json is empty");
			}
			config.fillMissing();
			return config;
		} catch (JsonParseException e) {
			throw new IOException(e.getMessage(), e);
		}
	}

	public void save() throws IOException {
		Files.createDirectories(FILE.getParent());
		Path temp = FILE.resolveSibling("bot-panel.json.tmp");
		try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
			GSON.toJson(this, writer);
		}
		try {
			Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Hand-edited files may leave fields out or set them to null. */
	private void fillMissing() {
		if (language == null) language = "auto";
		if (categories == null) categories = new ArrayList<>();
		if (bots == null) bots = new LinkedHashMap<>();
		if (points == null) points = new ArrayList<>();
		if (haulName == null || !Bots.validName(haulName + 1)) haulName = "mover";
		haulCount = Math.clamp(haulCount, 1, 9);
		flySpeed = Double.isFinite(flySpeed) ? Math.clamp(flySpeed, FlySpeed.MIN, FlySpeed.MAX) : 1;
		categories.removeIf(c -> c == null);
		points.removeIf(p -> p == null);
		bots.values().removeIf(list -> list == null);
		for (Category category : categories) {
			if (category.name == null) category.name = "";
			if (category.world == null) category.world = "";
			if (category.buttons == null) category.buttons = new ArrayList<>();
			category.buttons.removeIf(b -> b == null);
			for (Entry entry : category.buttons) {
				if (entry.name == null) entry.name = "";
				if (entry.commands == null) entry.commands = new ArrayList<>();
				entry.commands.removeIf(c -> c == null);
			}
		}
		for (Point point : points) {
			if (point.name == null) point.name = "";
			if (point.world == null) point.world = "";
			if (point.bot == null) point.bot = "";
			if (point.dimension == null) point.dimension = "minecraft:overworld";
			if (point.steps == null) point.steps = new ArrayList<>();
			point.steps.removeIf(s -> s == null || s.isBlank());
			if (point.action != null && !point.action.isBlank()) {
				point.steps.add(point.action);
			}
			point.action = null;
		}
	}

	static PanelConfig defaults() {
		PanelConfig config = new PanelConfig();
		config.categories.add(new Category("单人创造", SINGLEPLAYER,
				new Entry("永远白天", "/time set day", "/gamerule advance_time false"),
				new Entry("恢复昼夜", "/gamerule advance_time true"),
				new Entry("永远晴天", "/weather clear", "/gamerule advance_weather false"),
				new Entry("恢复天气", "/gamerule advance_weather true"),
				new Entry("创造", "/gamemode creative"),
				new Entry("生存", "/gamemode survival"),
				new Entry("旁观", "/gamemode spectator"),
				new Entry("穿墙开", "/carpet creativeNoClip true"),
				new Entry("穿墙关", "/carpet creativeNoClip false"),
				new Entry("和平", "/difficulty peaceful"),
				new Entry("困难", "/difficulty hard"),
				new Entry("tick 20", "/tick rate 20"),
				new Entry("tick 500", "/tick rate 500"),
				new Entry("WE 复制", "//copy"),
				new Entry("WE 粘贴", "//paste"),
				new Entry("WE 撤销", "//undo")));
		config.categories.add(new Category("我的指令", "",
				new Entry("显示 TPS", "/log tps"),
				new Entry("显示 mobcaps", "/log mobcaps")));
		return config;
	}
}
