package io.github.ingerm666.botpanel;

import static io.github.ingerm666.botpanel.Lang.t;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Features of other mods that can be turned on and off from the board. Everything goes through reflection, so none of
 * those mods is needed, and a feature that a mod renames or drops only loses its button.
 */
final class Switches {
	private static final String TWEAKEROO = "fi.dy.masa.tweakeroo.config.FeatureToggle";
	private static final String TWEAKERMORE = "me.fallenbreath.tweakermore.config.TweakerMoreConfigs";
	private static final String MINIHUD = "fi.dy.masa.minihud.config.RendererToggle";

	record Switch(String zh, String en, String hintZh, String hintEn, Item icon, boolean risky, Object option) {
		boolean on() {
			return get(option);
		}

		String name() {
			return t(zh, en);
		}

		String hint() {
			return t(hintZh, hintEn);
		}
	}

	/** In an exclusive group only one switch can be on. */
	record Group(String zh, String en, boolean exclusive, List<Switch> switches) {
		String name() {
			return t(zh, en);
		}
	}

	private static List<Group> groups;
	/** The line in the corner of the screen that names the container features that are on. */
	private static Object containerHint;
	private static Method getter;
	private static Method setter;

	private Switches() {
	}

	/** Only what is installed and usable. Built on first use, when all mods have finished loading. */
	static List<Group> groups() {
		if (groups == null) {
			groups = build();
		}
		return groups;
	}

	static long countOn() {
		return groups().stream().flatMap(g -> g.switches.stream()).filter(Switch::on).count();
	}

	static void toggle(Group group, Switch target) {
		boolean on = !target.on();
		if (on && group.exclusive) {
			group.switches.stream().filter(s -> s != target && s.on()).forEach(s -> set(s.option, false));
			if (containerHint != null) {
				set(containerHint, true);
			}
		}
		set(target.option, on);
		Sender.info(target.name() + (target.on() ? t("：开", ": on") : t("：关", ": off")));
	}

	static void allOff() {
		groups().stream().flatMap(g -> g.switches.stream()).filter(Switch::on).forEach(s -> set(s.option, false));
		Sender.info(t("全部关掉了", "All off"));
	}

	private static List<Group> build() {
		if (!FabricLoader.getInstance().isModLoaded("malilib")) {
			return List.of();
		}
		try {
			Class<?> type = Class.forName("fi.dy.masa.malilib.config.IConfigBoolean");
			getter = type.getMethod("getBooleanValue");
			setter = type.getMethod("setBooleanValue", boolean.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			BotPanelClient.LOGGER.warn("This malilib is not supported, the switches page stays hidden", e);
			return List.of();
		}
		containerHint = find("tweakermore", TWEAKERMORE, "CONTAINER_PROCESSOR_HINT");

		List<Group> all = new ArrayList<>();
		List<Switch> list = new ArrayList<>();
		add(list, "tweakeroo", TWEAKEROO, "TWEAK_TOOL_SWITCH", "自动换工具", "Tool switch",
				"挖什么方块，自动换成合适的工具", "Switches to the right tool for the block", Items.DIAMOND_PICKAXE, false);
		add(list, "tweakeroo", TWEAKEROO, "TWEAK_REPAIR_MODE", "经验修补", "Repair mode",
				"手上的修满了，自动换下一件要修的\n会和自动换工具抢手，别同时开", "Swaps repaired items for damaged ones\nFights with tool switch, use one at a time", Items.EXPERIENCE_BOTTLE, false);
		add(list, "tweakeroo", TWEAKEROO, "TWEAK_GAMMA_OVERRIDE", "夜视", "Bright view",
				"看黑的地方更清楚", "Makes dark places bright", Items.ENDER_EYE, false);
		group(all, "工具", "Tools", false, list);

		list = new ArrayList<>();
		add(list, "tweakeroo", TWEAKEROO, "TWEAK_FLEXIBLE_BLOCK_PLACEMENT", "灵活放置", "Flexible place",
				"按住快捷键放方块，可以指定朝向", "Hold its hotkey to choose the direction", Items.PISTON, false);
		add(list, "tweakeroo", TWEAKEROO, "TWEAK_AFTER_CLICKER", "中继器调档", "After clicker",
				"放下中继器时自动调好档位\n多点几下在 Tweakeroo 里设", "Sets a repeater right after placing it\nThe number of clicks is set in Tweakeroo", Items.REPEATER, false);
		add(list, "tweakermore", TWEAKERMORE, "SCHEMATIC_PRO_PLACE", "照投影放", "Schematic place",
				"自动拿对的方块，放错会拦住", "Picks the right block and stops wrong ones", Items.BRICKS, false);
		group(all, "建造", "Building", false, list);

		list = new ArrayList<>();
		add(list, "tweakermore", TWEAKERMORE, "AUTO_COLLECT_MATERIAL_LIST_ITEM", "拿投影材料", "Take materials",
				"打开箱子，自动拿投影还缺的材料", "Takes what the material list still needs", Items.CHEST, false);
		add(list, "tweakermore", TWEAKERMORE, "AUTO_PUT_BACK_EXISTED_ITEM", "放回箱子", "Put back",
				"箱子里已有的东西，从背包放回去", "Puts back items the container already has", Items.BARREL, false);
		add(list, "tweakermore", TWEAKERMORE, "AUTO_FILL_CONTAINER", "装满箱子", "Fill container",
				"把背包里占格最多的东西装进去", "Fills it with the item you carry most of", Items.HOPPER, true);
		add(list, "tweakermore", TWEAKERMORE, "AUTO_CLEAN_CONTAINER", "清空箱子", "Empty container",
				"把箱子里的东西全部扔出来\n每个打开的箱子都会，用完就关", "Throws out everything inside\nEvery container you open, so turn it off after", Items.LAVA_BUCKET, true);
		group(all, "开箱子时自动做（同时只能开一个）", "When opening a container (one at a time)", true, list);

		list = new ArrayList<>();
		add(list, "tweakermore", TWEAKERMORE, "SHULKER_BOX_ITEM_CONTENT_HINT", "潜影盒内容", "Shulker content",
				"盒子图标上显示里面装的是什么", "Shows on the icon what is inside", Items.SHULKER_BOX, false);
		add(list, "minihud", MINIHUD, "OVERLAY_LIGHT_LEVEL", "亮度", "Light level",
				"显示方块亮度，防刷怪", "Shows where monsters can spawn", Items.TORCH, false);
		add(list, "minihud", MINIHUD, "OVERLAY_SLIME_CHUNKS_OVERLAY", "史莱姆区块", "Slime chunks",
				"显示史莱姆区块的范围\n服务器上要先让 MiniHUD 知道种子", "Outlines slime chunks\nOn a server MiniHUD needs the seed", Items.SLIME_BALL, false);
		add(list, "minihud", MINIHUD, "OVERLAY_VILLAGER_INFO", "村民附魔书", "Villager books",
				"显示村民卖的附魔书", "Shows the enchanted books villagers sell", Items.ENCHANTED_BOOK, false);
		add(list, "tweakermore", TWEAKERMORE, "PISTORDER", "活塞顺序", "Piston order",
				"空手右键活塞，显示推方块的顺序", "Use a piston with an empty hand to see the order", Items.STICKY_PISTON, false);
		group(all, "显示", "Display", false, list);
		return all;
	}

	private static void group(List<Group> all, String zh, String en, boolean exclusive, List<Switch> list) {
		if (!list.isEmpty()) {
			all.add(new Group(zh, en, exclusive, list));
		}
	}

	private static void add(List<Switch> list, String mod, String holder, String field, String zh, String en, String hintZh, String hintEn, Item icon, boolean risky) {
		Object option = find(mod, holder, field);
		if (option != null) {
			list.add(new Switch(zh, en, hintZh, hintEn, icon, risky, option));
		}
	}

	private static Object find(String mod, String holder, String field) {
		if (!FabricLoader.getInstance().isModLoaded(mod)) {
			return null;
		}
		try {
			Object option = Class.forName(holder).getField(field).get(null);
			if (!getter.getDeclaringClass().isInstance(option) || holder.equals(TWEAKERMORE) && !usable(option)) {
				return null;
			}
			return option;
		} catch (ReflectiveOperationException | LinkageError e) {
			BotPanelClient.LOGGER.warn("No switch for {} {}: {}", mod, field, e.toString());
			return null;
		}
	}

	/** TweakerMore keeps options in its list whose own requirements, such as Litematica, are missing. */
	private static boolean usable(Object option) throws ReflectiveOperationException {
		Class<?> base = Class.forName("fi.dy.masa.malilib.config.IConfigBase");
		Object found = Class.forName(TWEAKERMORE).getMethod("getOptionFromConfig", base).invoke(null, option);
		Object details = ((java.util.Optional<?>) found).orElse(null);
		return details != null && (boolean) details.getClass().getMethod("isEnabled").invoke(details);
	}

	private static boolean get(Object option) {
		try {
			return (boolean) getter.invoke(option);
		} catch (ReflectiveOperationException e) {
			BotPanelClient.LOGGER.error("Could not read a switch", e);
			return false;
		}
	}

	private static void set(Object option, boolean value) {
		try {
			setter.invoke(option, value);
		} catch (ReflectiveOperationException e) {
			BotPanelClient.LOGGER.error("Could not set a switch", e);
			Sender.info(t("没改成，看日志", "That did not work, see the log"));
		}
	}
}
