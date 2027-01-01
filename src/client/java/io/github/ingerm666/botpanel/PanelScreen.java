package io.github.ingerm666.botpanel;

import static io.github.ingerm666.botpanel.Lang.t;

import io.github.ingerm666.botpanel.PanelConfig.Category;
import io.github.ingerm666.botpanel.PanelConfig.Entry;
import io.github.ingerm666.botpanel.PanelConfig.Point;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The board: pages on the left, buttons on the right, the last command and its reply at the bottom. */
public final class PanelScreen extends Screen {
	private static final int ROW = 20;
	private static final int BUTTON = 18;
	private static final int GAP = 3;
	private static final int PAD = 6;
	private static final int COLUMNS = 3;
	private static final int COMMAND_ROWS = 5;
	private static final double[] TICK_STOPS = {1, 2, 5, 10, 15, 20, 30, 40, 60, 80, 100, 150, 200, 300, 400, 500};
	private static final double MAX_TICK_RATE = 10000;
	private static final double[] FLY_STOPS = {0.25, 0.5, 0.75, 1, 1.5, 2, 3, 4, 5, 6, 8, 10, 15, 20};

	private enum Page { BOTS, HAUL, POINTS, SWITCHES, CATEGORY }

	private enum Form { NONE, ENTRY, CATEGORY, STEPS, ADD_STEP, ADD_BOT }

	private record Label(String text, int x, int y) {
	}

	// Kept between openings, so the board comes back the way it was left.
	private static Page page = Page.BOTS;
	private static int category;
	private static String selectedBot = "";
	private static String interval = "20";

	private final String world = BotPanelClient.worldKey();
	private final List<Label> labels = new ArrayList<>();
	/** What the switches do, shown at the bottom while the mouse is on one. */
	private final Map<FlatButton, String> hints = new HashMap<>();

	private Form form = Form.NONE;
	private boolean editing;
	private boolean confirmDelete;
	private int gridPage;
	private int botOffset;
	private int navOffset;
	private Point selectedPoint;
	private List<String> shownOnline = List.of();
	private String newBot = "";
	private String pointName = "";
	private String customStep = "";
	private String haulName;
	private String haulCount;

	private Entry entry;
	private boolean entryIsNew;
	private String formName = "";
	private String formWorld = "";
	private final String[] formCommands = new String[COMMAND_ROWS];

	private int left;
	private int top;
	private int panelWidth;
	private int panelHeight;
	private int navWidth;
	private int mainX;
	private int mainWidth;

	public PanelScreen() {
		super(Component.literal("Bot Panel"));
	}

	private PanelConfig config() {
		return BotPanelClient.config();
	}

	private List<Category> categories() {
		return config().categories.stream().filter(c -> c.visibleIn(world)).toList();
	}

	@Override
	protected void init() {
		labels.clear();
		hints.clear();
		panelWidth = Math.min(width - 8, 400);
		panelHeight = Math.min(height - 4, 236);
		left = (width - panelWidth) / 2;
		top = (height - panelHeight) / 2;
		navWidth = Math.min(80, panelWidth / 4);
		mainX = left + navWidth + 2 * PAD;
		mainWidth = panelWidth - navWidth - 3 * PAD;

		List<String> bots = config().botsIn(world);
		if (!bots.contains(selectedBot)) {
			selectedBot = bots.isEmpty() ? "" : bots.getFirst();
		}
		List<Category> categories = categories();
		if (page == Page.CATEGORY && category >= categories.size()) {
			page = Page.BOTS;
		}

		initNav(categories);
		if (form == Form.ENTRY) {
			initEntryForm();
		} else if (form == Form.CATEGORY) {
			initCategoryForm();
		} else if (form == Form.STEPS && selectedPoint != null) {
			initSteps();
		} else if (form == Form.ADD_STEP && selectedPoint != null) {
			initAddStep();
		} else if (page == Page.BOTS && (form == Form.ADD_BOT || bots.isEmpty())) {
			initAddBot(bots);
		} else if (page == Page.BOTS) {
			initBots(bots);
		} else if (page == Page.HAUL) {
			initHaul();
		} else if (page == Page.POINTS) {
			initPoints();
		} else if (page == Page.SWITCHES) {
			initSwitches();
		} else {
			initCategory(categories.get(category));
		}
	}

	/** No text box starts focused, so the open key also closes the board. */
	@Override
	protected void setInitialFocus() {
	}

	// ---- navigation ----

	private void initNav(List<Category> categories) {
		int x = left + PAD;
		int y = top + PAD;
		navButton(t("假人", "Bots"), x, y, Items.PLAYER_HEAD, page == Page.BOTS, () -> page = Page.BOTS);
		navButton(t("搬运", "Haul"), x, y + ROW, Items.CHEST, page == Page.HAUL, () -> page = Page.HAUL);
		navButton(t("记录点", "Points"), x, y + 2 * ROW, Items.LODESTONE, page == Page.POINTS, () -> page = Page.POINTS);

		int row = 3;
		if (!Switches.groups().isEmpty()) {
			navButton(t("开关", "Switches"), x, y + ROW * row++, Items.LEVER, page == Page.SWITCHES, () -> page = Page.SWITCHES);
		}

		int slots = Math.max(1, (panelHeight - 2 * PAD) / ROW - 1 - row);
		boolean overflow = categories.size() > slots;
		int shown = overflow ? Math.max(1, slots - 1) : slots;
		if (navOffset >= categories.size()) {
			navOffset = 0;
		}
		for (int i = navOffset; i < Math.min(categories.size(), navOffset + shown); i++) {
			int index = i;
			navButton(categories.get(i).name, x, y + ROW * row++,
					categories.get(i).world.startsWith(PanelConfig.SINGLEPLAYER) ? Items.GRASS_BLOCK : Items.COMMAND_BLOCK, page == Page.CATEGORY && category == i, () -> {
				page = Page.CATEGORY;
				category = index;
			});
		}
		if (overflow) {
			button(t("更多…", "More…"), x, y + ROW * row++, navWidth, () -> {
				navOffset += shown;
				rebuildWidgets();
			});
		}
		button(t("+ 分类", "+ Category"), x, top + panelHeight - PAD - BUTTON, navWidth, () -> {
			Category added = new Category(t("新分类", "New"), world);
			config().categories.add(added);
			page = Page.CATEGORY;
			category = categories().indexOf(added);
			BotPanelClient.save();
			openCategoryForm(added);
		});
	}

	private void navButton(String text, int x, int y, Item icon, boolean selected, Runnable go) {
		button(text, x, y, navWidth, () -> {
			go.run();
			form = Form.NONE;
			editing = false;
			confirmDelete = false;
			gridPage = 0;
			rebuildWidgets();
		}).nav().icon(icon).selected(selected);
	}

	// ---- bots ----

	private void initBots(List<String> bots) {
		int y = top + PAD;
		shownOnline = onlineBots();
		int slots = 3;
		int side = 18;
		boolean overflow = bots.size() > slots;
		if (botOffset >= bots.size()) {
			botOffset = 0;
		}
		int chipSpace = mainWidth - (overflow ? 2 : 1) * (side + GAP);
		int chip = (chipSpace - (slots - 1) * GAP) / slots;
		for (int i = botOffset; i < Math.min(bots.size(), botOffset + slots); i++) {
			String bot = bots.get(i);
			button((Bots.online(bot) ? "§a● §r" : "§7○ §r") + bot, mainX + (i - botOffset) * (chip + GAP), y, chip, () -> {
				selectedBot = bot;
				rebuildWidgets();
			}).selected(bot.equals(selectedBot));
		}
		if (overflow) {
			button("›", mainX + mainWidth - 2 * side - GAP, y, side, () -> {
				botOffset += slots;
				rebuildWidgets();
			}, t("更多假人", "More bots"));
		}
		button("+", mainX + mainWidth - side, y, side, () -> openForm(Form.ADD_BOT), t("添加或移除假人", "Add or remove a bot"));

		y += ROW + 1;
		label(t("位置", "Place"), mainX, y + 1);
		y += 11;
		grid(0, y, t("照我的样子召唤", "Spawn like me"), () -> withBot(Bots::spawnLikeMe),
				t("用我现在的位置和朝向。已在线会先下线再过来；我在车上时，等我下车它就坐上去。",
						"Uses my place and view. If it is online it moves here; if I am riding, it takes the seat once I get out."))
				.primary().icon(Items.ARMOR_STAND);
		grid(1, y, t("看我看的地方", "Look where I look"), () -> withBot(Bots::lookWhereILook),
				t("对准我准星指着的那个点", "Aims at the point under my crosshair")).icon(Items.ENDER_EYE);
		grid(2, y, t("存成记录点", "Save as point"), () -> withBot(this::savePoint), null).icon(Items.LODESTONE);
		action(3, y, t("坐上旁边的车", "Ride nearest"), "mount");
		action(4, y, t("下车", "Dismount"), "dismount");
		action(5, y, t("下线", "Remove from game"), "kill").danger();

		y += 2 * ROW;
		label(t("动作", "Actions"), mainX, y + 2);
		String every = t("定时间隔 (tick)", "Interval (ticks)");
		label(every, mainX + mainWidth - 36 - font.width(every), y + 2);
		box(interval, "20", mainX + mainWidth - 32, y - 1, 32, 5, 12, value -> interval = value);
		y += 13;
		action(0, y, t("右键一次", "Use once"), "use once");
		action(1, y, t("一直右键", "Hold use"), "use continuous");
		grid(2, y, t("定时右键", "Use every…"), () -> actEvery("use"), null).icon(Items.CLOCK);
		action(3, y, t("左键一次", "Attack once"), "attack once");
		action(4, y, t("一直左键", "Hold attack"), "attack continuous");
		grid(5, y, t("定时左键", "Attack every…"), () -> actEvery("attack"), null).icon(Items.CLOCK);
		action(6, y, t("停止动作", "Stop"), "stop");
		action(7, y, t("潜行", "Sneak"), "sneak");
		action(8, y, t("取消潜行", "Unsneak"), "unsneak");

		y += 3 * ROW;
		label(t("物品", "Items"), mainX, y + 1);
		y += 11;
		grid(0, y, t("扔出所有东西", "Drop everything"), () -> act("dropStack all"),
				t("背包、盔甲和副手全部扔出来", "Inventory, armor and off hand")).danger().icon(iconFor("dropStack all"));
		action(1, y, t("扔出手上这组", "Drop held stack"), "dropStack mainhand");
		action(2, y, t("换到副手", "Swap hands"), "swapHands");
		hotbarRow(y + ROW, slot -> act("hotbar " + slot));
	}

	private FlatButton action(int index, int y, String text, String action) {
		return grid(index, y, text, () -> act(action), null).icon(iconFor(action));
	}

	private static Item iconFor(String action) {
		return switch (action) {
			case "use once" -> Items.IRON_HOE;
			case "use continuous" -> Items.DIAMOND_HOE;
			case "attack once" -> Items.IRON_SWORD;
			case "attack continuous" -> Items.DIAMOND_SWORD;
			case "stop" -> Items.REDSTONE_BLOCK;
			case "sneak" -> Items.LEATHER_BOOTS;
			case "unsneak" -> Items.FEATHER;
			case "dropStack all" -> Items.HOPPER;
			case "dropStack mainhand" -> Items.DROPPER;
			case "swapHands" -> Items.SHIELD;
			case "mount" -> Items.MINECART;
			case "dismount" -> Items.RAIL;
			case "jump once" -> Items.SLIME_BALL;
			case "kill" -> Items.BARRIER;
			default -> null;
		};
	}

	/** Shown by the + button, and right away while there is no bot yet. */
	private void initAddBot(List<String> bots) {
		int y = top + PAD;
		int small = Math.min(56, mainWidth / 4);
		label(t("新假人的名字", "Name of the new bot"), mainX, y + 1);
		y += 12;
		box(newBot, t("英文、数字、下划线", "Letters, digits and _"), mainX, y, mainWidth - small - GAP, 16, value -> newBot = value);
		button(t("添加", "Add"), mainX + mainWidth - small, y, small, this::addBot).primary();
		if (bots.isEmpty()) {
			return;
		}
		y += ROW + 8;
		button(t("把 ", "Take ") + selectedBot + t(" 从看板移除", " off the board"), mainX, y, 2 * cell() + GAP, this::removeBot,
				t("只从看板里去掉名字，不影响游戏里的假人", "Only takes the name off the board")).danger();
		grid(2, y, t("返回", "Back"), () -> openForm(Form.NONE), null);
	}

	/** Nine small buttons that choose the held slot. */
	private void hotbarRow(int y, java.util.function.IntConsumer choose) {
		String text = t("手持", "Hold");
		int start = font.width(text) + 5;
		int w = (mainWidth - start - 8 * 2) / 9;
		label(text, mainX, y + 5);
		for (int i = 0; i < 9; i++) {
			int slot = i + 1;
			button(String.valueOf(slot), mainX + start + i * (w + 2), y, w, () -> choose.accept(slot),
					t("手上换成快捷栏第 ", "Hold hotbar slot ") + slot + t(" 格", ""));
		}
	}

	// ---- hauling ----

	private void initHaul() {
		List<String> bots = config().haulers();
		shownOnline = onlineBots();
		int y = top + PAD;
		for (int i = 0; i < bots.size(); i++) {
			String bot = bots.get(i);
			label((Bots.online(bot) ? "§a● §f" : "§7○ ") + bot, mainX + i % COLUMNS * (cell() + GAP), y + 3 + i / COLUMNS * 13);
		}
		y += (bots.size() + COLUMNS - 1) / COLUMNS * 13 + 6;

		int half = (mainWidth - GAP) / 2;
		int right = mainX + half + GAP;
		button(t("全部生成", "Call all"), mainX, y, half, () -> Bots.summon(bots),
				t("都到我这里来，已经在线的也会过来", "All of them come to me, also those already online")).primary().icon(Items.ARMOR_STAND);
		button(t("全部消失", "Send all away"), right, y, half, () -> Bots.dismiss(bots),
				t("全部下线，身上的东西留着", "They leave and keep their items")).icon(Items.ENDER_PEARL);
		button(t("生成并卸货", "Call and unload"), mainX, y + ROW, half, () -> Bots.unload(bots),
				t("都到我这里来，扔出身上所有东西，然后消失", "They come to me, throw out everything and leave")).danger().icon(Items.HOPPER);
		button(t("全部扔出", "Drop everything"), right, y + ROW, half, () -> Bots.dropAll(bots),
				t("在线的假人原地扔出身上所有东西，不消失", "They throw out everything where they stand, and stay")).danger().icon(Items.DROPPER);

		y += 2 * ROW + 8;
		if (haulName == null) {
			haulName = config().haulName;
			haulCount = String.valueOf(config().haulCount);
		}
		int small = Math.min(56, mainWidth / 4);
		int count = 24;
		label(t("名字（后面自动加编号）和数量", "Name (a number is added) and count"), mainX, y);
		y += 12;
		int nameWidth = mainWidth - small - count - 2 * GAP;
		box(haulName, "", mainX, y, nameWidth, 15, value -> haulName = value);
		box(haulCount, "4", mainX + nameWidth + GAP, y, count, 1, value -> haulCount = value);
		button(t("保存", "Save"), mainX + mainWidth - small, y, small, this::saveHaul);
	}

	private void saveHaul() {
		String name = haulName.strip();
		if (!Bots.validName(name + 1)) {
			Sender.info(t("名字只能用英文、数字、下划线，最多 15 个字", "Use letters, digits and _ only, 15 at most"));
			return;
		}
		if (!haulCount.matches("[1-9]")) {
			Sender.info(t("数量填 1 到 9", "The count must be 1 to 9"));
			return;
		}
		config().haulName = name;
		config().haulCount = Integer.parseInt(haulCount);
		BotPanelClient.save();
		rebuildWidgets();
	}

	private List<String> onlineBots() {
		List<String> shown = page == Page.HAUL ? config().haulers() : config().botsIn(world);
		return shown.stream().filter(Bots::online).toList();
	}

	private void withBot(java.util.function.Consumer<String> action) {
		if (selectedBot.isEmpty()) {
			Sender.info(t("先选一个假人", "Pick a bot first"));
		} else {
			action.accept(selectedBot);
		}
	}

	private void act(String action) {
		withBot(bot -> Bots.act(bot, action));
	}

	private void actEvery(String action) {
		int ticks = ticks();
		if (ticks > 0) {
			act(action + " interval " + ticks);
		}
	}

	/** The number in the tick box, or 0 after telling the player it is not usable. */
	private static int ticks() {
		try {
			int ticks = Integer.parseInt(interval.strip());
			if (ticks > 0) {
				return ticks;
			}
		} catch (NumberFormatException e) {
			// Reported below.
		}
		Sender.info(t("tick 要填大于 0 的整数", "Ticks must be a whole number above 0"));
		return 0;
	}

	private void addBot() {
		String name = newBot.strip();
		List<String> bots = config().botsIn(world);
		if (!Bots.validName(name)) {
			Sender.info(t("名字只能用英文、数字、下划线，最多 16 个字", "Use letters, digits and _ only, 16 at most"));
			return;
		}
		if (bots.stream().noneMatch(name::equalsIgnoreCase)) {
			bots.add(name);
			selectedBot = name;
			botOffset = (bots.size() - 1) / 3 * 3;
			BotPanelClient.save();
		}
		newBot = "";
		openForm(Form.NONE);
	}

	private void removeBot() {
		withBot(bot -> {
			config().botsIn(world).remove(bot);
			BotPanelClient.save();
			openForm(Form.NONE);
		});
	}

	private void savePoint(String bot) {
		boolean known = Bots.knowsPose(bot);
		Point point = Bots.poseToSave(bot);
		point.world = world;
		int number = 1;
		for (Point other : config().points) {
			if (other.world.equals(world) && other.bot.equalsIgnoreCase(bot)) {
				number++;
			}
		}
		point.name = bot + " " + number;
		config().points.add(point);
		BotPanelClient.save();
		Sender.info(t("已存：", "Saved: ") + point.name + (known
				? t("（假人的位置）", " (the bot's place)")
				: t("（没召唤过它，存的是我的位置）", " (not spawned from here yet, saved my own place)")));
	}

	// ---- points ----

	private void initPoints() {
		List<Point> points = config().points.stream().filter(p -> p.world.equals(world)).toList();
		if (!points.contains(selectedPoint)) {
			selectedPoint = points.isEmpty() ? null : points.getFirst();
			pointName = selectedPoint == null ? "" : selectedPoint.name;
		}
		int y = top + PAD;
		int rows = Math.max(1, (statusY() - y - 3 * ROW - 6) / ROW);
		if (points.isEmpty()) {
			label(t("这个世界还没有记录点。", "No points in this world yet."), mainX, y + 5);
			label(t("去“假人”页点“存成记录点”。", "Use \"Save as point\" on the Bots page."), mainX, y + 17);
			return;
		}
		boolean overflow = points.size() > rows;
		int perPage = overflow ? Math.max(1, rows - 1) : rows;
		if (gridPage * perPage >= points.size()) {
			gridPage = 0;
		}
		int start = gridPage * perPage;
		for (int i = start; i < Math.min(points.size(), start + perPage); i++) {
			Point point = points.get(i);
			int rowY = y + (i - start) * ROW;
			button(describe(point), mainX, rowY, mainWidth, () -> {
				selectedPoint = point;
				pointName = point.name;
				confirmDelete = false;
				rebuildWidgets();
			}, null).selected(point == selectedPoint);
		}
		if (overflow) {
			button(t("下一页", "Next page"), mainX, y + perPage * ROW, mainWidth, () -> {
				gridPage++;
				rebuildWidgets();
			});
		}

		y = statusY() - 3 * ROW - 3;
		grid(0, y, t("恢复假人", "Bring it back"), () -> {
			if (!Bots.validName(selectedPoint.bot)) {
				Sender.info(t("这个点里的假人名字不对", "The bot name in this point is not valid"));
				return;
			}
			Bots.restore(selectedPoint);
		}, t("召唤到这个点，对好朝向，再依次做完操作", "Spawns it there, sets the view, then runs the steps")).primary().icon(Items.ARMOR_STAND);
		grid(1, y, t("只做操作", "Run steps"), () -> Bots.runSteps(selectedPoint),
				t("不重新召唤，让在线的假人把操作做一遍", "Runs the steps on the bot without respawning it")).icon(Items.REPEATER);
		grid(2, y, t("编辑操作", "Edit steps"), () -> openForm(Form.STEPS), null).icon(Items.WRITABLE_BOOK);
		grid(3, y, t("换成我的位置", "Use my place"), () -> {
			Point mine = Bots.myPose(selectedPoint.bot);
			selectedPoint.dimension = mine.dimension;
			selectedPoint.x = mine.x;
			selectedPoint.y = mine.y;
			selectedPoint.z = mine.z;
			selectedPoint.yaw = mine.yaw;
			selectedPoint.pitch = mine.pitch;
			selectedPoint.mount = mine.mount;
			BotPanelClient.save();
			Sender.info(t("已更新：", "Updated: ") + selectedPoint.name);
			rebuildWidgets();
		}, null).icon(Items.COMPASS);
		grid(4, y, deleteText(), () -> {
			if (!confirmDelete) {
				confirmDelete = true;
			} else {
				confirmDelete = false;
				config().points.remove(selectedPoint);
				BotPanelClient.save();
			}
			rebuildWidgets();
		}, null).danger().icon(Items.LAVA_BUCKET);
		y += 2 * ROW;
		int small = Math.min(56, mainWidth / 4);
		box(pointName, t("名字", "Name"), mainX, y, mainWidth - small - GAP, 40, value -> pointName = value);
		button(t("改名", "Rename"), mainX + mainWidth - small, y, small, () -> {
			if (!pointName.isBlank()) {
				selectedPoint.name = pointName.strip();
				BotPanelClient.save();
				rebuildWidgets();
			}
		});
	}

	private static String describe(Point point) {
		StringBuilder text = new StringBuilder(point.name).append(" §7· ").append(point.bot);
		text.append(String.format(" · %d %d %d", (int) Math.floor(point.x), (int) Math.floor(point.y), (int) Math.floor(point.z)));
		if (point.mount) {
			text.append(t(" · 坐车", " · riding"));
		}
		if (!point.steps.isEmpty()) {
			text.append(" · ").append(Steps.summary(point.steps));
		}
		return text.toString();
	}

	// ---- steps of a point ----

	private void openForm(Form next) {
		form = next;
		gridPage = 0;
		confirmDelete = false;
		rebuildWidgets();
	}

	private void initSteps() {
		List<String> steps = selectedPoint.steps;
		int y = top + PAD;
		label(selectedPoint.name + t("：到位后依次做", ": in order, once in place"), mainX, y);
		y += 12;
		int bottom = statusY() - ROW - 3;
		int rows = Math.max(1, (bottom - y) / ROW);
		boolean overflow = steps.size() > rows;
		int perPage = overflow ? Math.max(1, rows - 1) : rows;
		if (gridPage * perPage >= steps.size()) {
			gridPage = 0;
		}
		if (steps.isEmpty()) {
			label(t("还没有操作，点下面添加", "No steps yet, add one below"), mainX, y + 5);
		}
		int small = 18;
		int wide = mainWidth - 3 * (small + 2);
		int start = gridPage * perPage;
		for (int i = start; i < Math.min(steps.size(), start + perPage); i++) {
			int index = i;
			int rowY = y + (i - start) * ROW;
			label(font.plainSubstrByWidth((i + 1) + ". " + Steps.describe(steps.get(i)), wide - 4), mainX + 2, rowY + 5);
			button("↑", mainX + wide + 2, rowY, small, () -> moveStep(index, index - 1));
			button("↓", mainX + wide + small + 4, rowY, small, () -> moveStep(index, index + 1));
			button("§c✕", mainX + wide + 2 * small + 6, rowY, small, () -> {
				String removed = steps.remove(index);
				BotPanelClient.save();
				Sender.info(t("已删掉：", "Removed: ") + Steps.describe(removed));
				rebuildWidgets();
			});
		}
		if (overflow) {
			button(t("下一页", "Next page"), mainX, y + perPage * ROW, mainWidth, () -> {
				gridPage++;
				rebuildWidgets();
			});
		}
		grid(0, bottom, t("+ 添加操作", "+ Add step"), () -> openForm(Form.ADD_STEP), null).primary();
		grid(1, bottom, t("试一遍", "Try it"), () -> Bots.runSteps(selectedPoint),
				t("让在线的假人把操作做一遍", "Runs the steps on the bot now"));
		grid(2, bottom, t("返回", "Back"), () -> openForm(Form.NONE), null);
	}

	private void moveStep(int from, int to) {
		List<String> steps = selectedPoint.steps;
		if (to >= 0 && to < steps.size()) {
			java.util.Collections.swap(steps, from, to);
			BotPanelClient.save();
			rebuildWidgets();
		}
	}

	private void initAddStep() {
		int y = top + PAD;
		label(t("点一下就加到最后", "Click to add at the end"), mainX, y + 2);
		box(interval, "20", mainX + mainWidth - 32, y - 1, 32, 5, 12, value -> interval = value);
		label("tick", mainX + mainWidth - 36 - font.width("tick"), y + 2);
		y += 14;
		String[] simple = {"use once", "use continuous", "", "attack once", "attack continuous", "",
				"stop", "sneak", "unsneak", "dropStack all", "dropStack mainhand", "swapHands", "mount", "dismount", "jump once"};
		for (int i = 0; i < simple.length; i++) {
			String step = simple[i];
			if (!step.isEmpty()) {
				grid(i, y, Steps.describe(step), () -> addStep(step), null).icon(iconFor(step));
			}
		}
		grid(2, y, t("定时右键", "Use every…"), () -> addTimed("use interval "), t("间隔用右上角的 tick", "Uses the ticks at the top right")).icon(Items.CLOCK);
		grid(5, y, t("定时左键", "Attack every…"), () -> addTimed("attack interval "), t("间隔用右上角的 tick", "Uses the ticks at the top right")).icon(Items.CLOCK);
		grid(15, y, t("等一会儿", "Wait"), () -> addTimed("wait "), t("等右上角那么多 tick，20 tick 是 1 秒", "Waits the ticks at the top right, 20 is one second")).icon(Items.CLOCK);
		grid(16, y, t("看我看的地方", "Look where I look"), () -> {
			String look = Bots.lookStep();
			if (look == null) {
				Sender.info(t("准星没指着方块", "You are not looking at a block"));
			} else {
				addStep(look);
			}
		}, null).icon(Items.ENDER_EYE);
		grid(17, y, t("返回", "Back"), () -> openForm(Form.STEPS), null);
		y += 6 * ROW;
		hotbarRow(y, slot -> addStep("hotbar " + slot));
		y += ROW;
		int small = Math.min(56, mainWidth / 4);
		box(customStep, t("自己写：/指令、!!指令", "Your own: /command"), mainX, y, mainWidth - small - GAP, 256, value -> customStep = value);
		button(t("添加", "Add"), mainX + mainWidth - small, y, small, () -> {
			if (!customStep.isBlank()) {
				String step = customStep.strip();
				customStep = "";
				addStep(step);
				rebuildWidgets();
			}
		});
	}

	private void addTimed(String prefix) {
		int ticks = ticks();
		if (ticks > 0) {
			addStep(prefix + ticks);
		}
	}

	private void addStep(String step) {
		selectedPoint.steps.add(step);
		BotPanelClient.save();
		Sender.info(t("已加第 ", "Added step ") + selectedPoint.steps.size() + t(" 步：", ": ") + Steps.describe(step));
	}

	private String deleteText() {
		return confirmDelete ? t("§c再点一次删除", "§cClick again") : t("删除", "Delete");
	}

	// ---- switches of other mods ----

	private void initSwitches() {
		int y = top + PAD;
		// The top right corner stays empty: TweakerMore draws its reminder over it.
		label(t("开着 ", "On: ") + Switches.countOn() + t(" 个", ""), mainX + cell() + GAP + 4, y + 5);
		grid(0, y, t("全部关掉", "All off"), () -> {
			Switches.allOff();
			rebuildWidgets();
		}, null).danger();
		y += ROW - 2;
		for (Switches.Group group : Switches.groups()) {
			label(group.name(), mainX, y + 1);
			y += 11;
			int index = 0;
			for (Switches.Switch option : group.switches()) {
				FlatButton button = grid(index++, y, option.name(), () -> {
					Switches.toggle(group, option);
					rebuildWidgets();
				}, null).icon(option.icon()).toggle(option.on(), option.risky());
				hints.put(button, option.hint());
			}
			y += (index + COLUMNS - 1) / COLUMNS * ROW;
		}
	}

	// ---- custom buttons ----

	private void initCategory(Category current) {
		int y = top + PAD;
		grid(0, y, editing ? t("§e完成编辑", "§eDone editing") : t("编辑按钮", "Edit buttons"), () -> {
			editing = !editing;
			rebuildWidgets();
		}, null);
		grid(1, y, t("+ 按钮", "+ Button"), () -> {
			entry = new Entry();
			entryIsNew = true;
			openEntryForm();
		}, null);
		grid(2, y, t("分类设置", "Category"), () -> openCategoryForm(current), null);
		y += ROW + 4;
		if (current.world.startsWith(PanelConfig.SINGLEPLAYER) && world.startsWith(PanelConfig.SINGLEPLAYER)) {
			sliderRow(y, t("tick 速度", "Tick rate"), "", TICK_STOPS, minecraft.level.tickRateManager().tickrate(), 1, MAX_TICK_RATE,
					value -> Sender.send("/tick rate " + FlatSlider.text(value)));
			sliderRow(y + ROW, t("飞行速度", "Fly speed"), t(" 倍", "x"), FLY_STOPS, config().flySpeed, FlySpeed.MIN, FlySpeed.MAX, value -> {
				config().flySpeed = value;
				Sender.info(t("创造飞行速度：", "Creative fly speed: ") + FlatSlider.text(value) + t(" 倍", "x"));
				BotPanelClient.save();
			});
			y += 2 * ROW + 4;
		}

		int rows = Math.max(1, (statusY() - y) / ROW);
		boolean overflow = current.buttons.size() > rows * COLUMNS;
		int perPage = overflow ? Math.max(1, rows - 1) * COLUMNS : rows * COLUMNS;
		if (gridPage * perPage >= current.buttons.size()) {
			gridPage = 0;
		}
		int start = gridPage * perPage;
		for (int i = start; i < Math.min(current.buttons.size(), start + perPage); i++) {
			Entry item = current.buttons.get(i);
			grid(i - start, y, editing ? "§e" + item.name : item.name, () -> {
				if (editing) {
					entry = item;
					entryIsNew = false;
					openEntryForm();
				} else {
					Sender.sendAll(item.commands, selectedBot);
				}
			}, String.join("\n", item.commands));
		}
		if (overflow) {
			button(t("下一页", "Next page"), mainX, y + (rows - 1) * ROW, mainWidth, () -> {
				gridPage++;
				rebuildWidgets();
			});
		}
	}

	/** A slider for the usual values, and a box with a button for any other. */
	private void sliderRow(int y, String name, String unit, double[] stops, double now, double min, double max, DoubleConsumer set) {
		int side = 36;
		int sliderWidth = mainWidth - 2 * (side + GAP);
		EditBox[] box = new EditBox[1];
		FlatSlider slider = addRenderableWidget(new FlatSlider(mainX, y, sliderWidth, BUTTON, name, unit, stops, now, value -> {
			box[0].setValue(FlatSlider.text(value));
			set.accept(value);
		}));
		Runnable apply = () -> {
			double value;
			try {
				value = Double.parseDouble(box[0].getValue().strip());
			} catch (NumberFormatException e) {
				value = Double.NaN;
			}
			if (!(value >= min && value <= max)) {
				Sender.info(name + t(" 要填 ", " must be ") + FlatSlider.text(min) + t(" 到 ", " to ") + FlatSlider.text(max));
				return;
			}
			value = Math.round(value * 100) / 100.0;
			slider.show(value);
			set.accept(value);
		};
		box[0] = new EditBox(font, mainX + sliderWidth + GAP, y, side, BUTTON, Component.literal(name)) {
			@Override
			public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
				super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
				graphics.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? Theme.ACCENT : Theme.FIELD_BORDER);
			}

			@Override
			public boolean keyPressed(KeyEvent event) {
				if (event.isConfirmation()) {
					apply.run();
					return true;
				}
				return super.keyPressed(event);
			}
		};
		box[0].setMaxLength(6);
		box[0].setValue(FlatSlider.text(now));
		addRenderableWidget(box[0]);
		button(t("设置", "Set"), mainX + sliderWidth + side + 2 * GAP, y, side, apply);
	}

	private void openEntryForm() {
		form = Form.ENTRY;
		confirmDelete = false;
		formName = entry.name;
		for (int i = 0; i < COMMAND_ROWS; i++) {
			formCommands[i] = i < entry.commands.size() ? entry.commands.get(i) : "";
		}
		rebuildWidgets();
	}

	private void initEntryForm() {
		Category current = categories().get(category);
		int y = top + PAD;
		label(t("按钮名字", "Button name"), mainX, y);
		y += 11;
		box(formName, "", mainX, y, mainWidth, 40, value -> formName = value);
		y += ROW + 2;
		label(t("依次执行（/ 开头是指令，其他当聊天发出）", "Sent in order (/ = command, else chat)"), mainX, y);
		y += 11;
		for (int i = 0; i < COMMAND_ROWS; i++) {
			int index = i;
			box(formCommands[i], "", mainX, y + i * ROW, mainWidth, 256, value -> formCommands[index] = value);
		}
		y += COMMAND_ROWS * ROW + 1;
		int columns = 5;
		int w = (mainWidth - (columns - 1) * GAP) / columns;
		button(t("保存", "Save"), mainX, y, w, () -> saveEntry(current)).primary();
		button(t("取消", "Cancel"), mainX + (w + GAP), y, w, this::closeForm);
		if (!entryIsNew) {
			button("←", mainX + 2 * (w + GAP), y, w, () -> move(current, -1));
			button("→", mainX + 3 * (w + GAP), y, w, () -> move(current, 1));
			button(confirmDelete ? t("§c确定？", "§cSure?") : t("删除", "Delete"), mainX + 4 * (w + GAP), y, w, () -> {
				if (confirmDelete) {
					current.buttons.remove(entry);
					BotPanelClient.save();
					closeForm();
				} else {
					confirmDelete = true;
					rebuildWidgets();
				}
			}).danger();
		}
	}

	private void saveEntry(Category current) {
		List<String> commands = new ArrayList<>();
		for (String command : formCommands) {
			if (!command.isBlank()) {
				commands.add(command.strip());
			}
		}
		if (formName.isBlank() || commands.isEmpty()) {
			Sender.info(t("名字和至少一条指令都要填", "Fill in a name and at least one command"));
			return;
		}
		// The form shows the first rows only; longer lists from the file keep their tail.
		if (entry.commands.size() > COMMAND_ROWS) {
			commands.addAll(entry.commands.subList(COMMAND_ROWS, entry.commands.size()));
		}
		entry.name = formName.strip();
		entry.commands = commands;
		if (entryIsNew) {
			current.buttons.add(entry);
		}
		BotPanelClient.save();
		closeForm();
	}

	private void move(Category current, int by) {
		int from = current.buttons.indexOf(entry);
		int to = from + by;
		if (from >= 0 && to >= 0 && to < current.buttons.size()) {
			current.buttons.remove(from);
			current.buttons.add(to, entry);
			BotPanelClient.save();
			Sender.info(t("现在排第 ", "Now number ") + (to + 1));
		}
	}

	private void openCategoryForm(Category current) {
		form = Form.CATEGORY;
		confirmDelete = false;
		formName = current.name;
		formWorld = current.world;
		rebuildWidgets();
	}

	private void initCategoryForm() {
		Category current = categories().get(category);
		int y = top + PAD;
		label(t("分类名字", "Category name"), mainX, y);
		y += 11;
		box(formName, "", mainX, y, mainWidth, 40, value -> formName = value);
		y += ROW + 2;
		label(t("在哪里显示", "Show in"), mainX, y);
		y += 11;
		String[] scopes = {"", PanelConfig.SINGLEPLAYER, world};
		String[] names = {t("所有地方", "Everywhere"), t("所有单人档", "Singleplayer"), t("只在这里", "Only here")};
		for (int i = 0; i < scopes.length; i++) {
			// Saving "singleplayer" from a server would hide the category you are looking at.
			if (i == 1 && !world.startsWith(PanelConfig.SINGLEPLAYER)) {
				continue;
			}
			String scope = scopes[i];
			grid(i, y, names[i], () -> {
				formWorld = scope;
				rebuildWidgets();
			}, null).selected(formWorld.equals(scope));
		}
		y += ROW + 8;
		grid(0, y, t("保存", "Save"), () -> {
			if (formName.isBlank()) {
				Sender.info(t("名字不能空", "The name cannot be empty"));
				return;
			}
			current.name = formName.strip();
			current.world = formWorld;
			BotPanelClient.save();
			closeForm();
		}, null).primary();
		grid(1, y, t("取消", "Cancel"), this::closeForm, null);
		grid(2, y, deleteText(), () -> {
			if (confirmDelete) {
				config().categories.remove(current);
				BotPanelClient.save();
				page = Page.BOTS;
				closeForm();
			} else {
				confirmDelete = true;
				rebuildWidgets();
			}
		}, t("里面的按钮会一起删掉", "Deletes the buttons in it too")).danger();
	}

	private void closeForm() {
		form = Form.NONE;
		confirmDelete = false;
		rebuildWidgets();
	}

	// ---- widgets ----

	private int cell() {
		return (mainWidth - (COLUMNS - 1) * GAP) / COLUMNS;
	}

	private int statusY() {
		return top + panelHeight - 26;
	}

	private FlatButton grid(int index, int y, String text, Runnable action, String tooltip) {
		int x = mainX + index % COLUMNS * (cell() + GAP);
		return button(text, x, y + index / COLUMNS * ROW, cell(), action, tooltip);
	}

	private FlatButton button(String text, int x, int y, int width, Runnable action) {
		return button(text, x, y, width, action, null);
	}

	private FlatButton button(String text, int x, int y, int width, Runnable action, String tooltip) {
		FlatButton button = new FlatButton(x, y, width, BUTTON, text, action);
		if (tooltip != null && !tooltip.isBlank()) {
			button.setTooltip(Tooltip.create(Component.literal(tooltip)));
		}
		return addRenderableWidget(button);
	}

	private EditBox box(String value, String hint, int x, int y, int width, int maxLength, java.util.function.Consumer<String> onChange) {
		return box(value, hint, x, y, width, maxLength, BUTTON, onChange);
	}

	private EditBox box(String value, String hint, int x, int y, int width, int maxLength, int height, java.util.function.Consumer<String> onChange) {
		EditBox box = new EditBox(font, x, y, width, height, Component.literal(hint)) {
			@Override
			public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
				super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
				graphics.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? Theme.ACCENT : Theme.FIELD_BORDER);
			}
		};
		box.setMaxLength(maxLength);
		box.setValue(value);
		if (!hint.isEmpty()) {
			box.setHint(Component.literal("§8" + hint));
		}
		box.setResponder(onChange);
		return addRenderableWidget(box);
	}

	private void label(String text, int x, int y) {
		labels.add(new Label(text, x, y));
	}

	// ---- drawing and input ----

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int divider = left + navWidth + PAD + PAD / 2;
		graphics.fill(left, top, left + panelWidth, top + panelHeight, Theme.BACKGROUND);
		graphics.fill(left, top, divider, top + panelHeight, Theme.SIDEBAR);
		graphics.outline(left, top, panelWidth, panelHeight, Theme.LINE);
		graphics.fill(mainX, statusY() - 1, mainX + mainWidth, statusY(), Theme.LINE);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		for (Label label : labels) {
			graphics.text(font, label.text, label.x, label.y, Theme.LABEL, false);
		}
		String first = Sender.status();
		String second = Sender.reply();
		for (Map.Entry<FlatButton, String> hint : hints.entrySet()) {
			if (hint.getKey().isHoveredOrFocused()) {
				String[] lines = hint.getValue().split("\n");
				first = lines[0];
				second = lines.length > 1 ? lines[1] : "";
			}
		}
		graphics.text(font, fit(first), mainX, statusY() + 3, Theme.LABEL, false);
		graphics.text(font, fit(second), mainX, statusY() + 13, Theme.TEXT, false);
	}

	private String fit(String text) {
		return font.width(text) <= mainWidth ? text : font.plainSubstrByWidth(text, mainWidth - 8) + "…";
	}

	@Override
	public void tick() {
		super.tick();
		// Redraw the dots only when somebody joined or left: a rebuild would interrupt a click or a tooltip.
		if ((page == Page.BOTS || page == Page.HAUL) && form == Form.NONE && !(getFocused() instanceof EditBox) && !onlineBots().equals(shownOnline)) {
			rebuildWidgets();
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!(getFocused() instanceof EditBox) && BotPanelClient.openKey().matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
