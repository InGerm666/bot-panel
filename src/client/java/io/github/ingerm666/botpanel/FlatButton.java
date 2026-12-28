package io.github.ingerm666.botpanel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** A plain dark button with an optional small item icon in front of the text. */
final class FlatButton extends Button {
	private static final int ICON = 10;
	private static final int ICON_GAP = 3;
	private static final int MARGIN = 3;

	private int fill = Theme.BUTTON;
	private int hoverFill = Theme.BUTTON_HOVER;
	private int textColor = Theme.TEXT;
	private ItemStack icon = ItemStack.EMPTY;
	private boolean nav;
	private boolean selected;
	/** Shown at the right edge, for buttons that turn something on and off. */
	private String state = "";

	FlatButton(int x, int y, int width, int height, String text, Runnable action) {
		super(x, y, width, height, Component.literal(text), b -> action.run(), DEFAULT_NARRATION);
	}

	FlatButton icon(Item item) {
		icon = item == null ? ItemStack.EMPTY : new ItemStack(item);
		return this;
	}

	/** The one button of a page that is used most. */
	FlatButton primary() {
		fill = Theme.PRIMARY;
		hoverFill = Theme.PRIMARY_HOVER;
		textColor = Theme.PRIMARY_TEXT;
		return this;
	}

	/** Throws things away or takes a bot out of the game. */
	FlatButton danger() {
		fill = Theme.DANGER;
		hoverFill = Theme.DANGER_HOVER;
		textColor = Theme.DANGER_TEXT;
		return this;
	}

	/** Lit while it is on: green, or red for what can cost items when it is forgotten. */
	FlatButton toggle(boolean on, boolean risky) {
		state = on ? Lang.t("开", "on") : Lang.t("关", "off");
		if (on && risky) {
			fill = Theme.RISKY;
			hoverFill = Theme.RISKY_HOVER;
			textColor = Theme.PRIMARY_TEXT;
			return this;
		}
		return on ? primary() : this;
	}

	/** Left-aligned and without a box, for the list of pages. */
	FlatButton nav() {
		nav = true;
		return this;
	}

	FlatButton selected(boolean value) {
		selected = value;
		return this;
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int x = getX();
		int y = getY();
		if (!nav || selected || isHovered()) {
			graphics.fill(x, y, x + width, y + height, isHovered() ? hoverFill : fill);
		}
		if (selected && nav) {
			graphics.fill(x, y, x + 2, y + height, Theme.ACCENT);
		} else if (selected || isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
			graphics.outline(x, y, width, height, Theme.ACCENT);
		}

		Font font = Minecraft.getInstance().font;
		int textWidth = font.width(getMessage());
		int space = width - 2 * MARGIN;
		if (!state.isEmpty()) {
			int stateWidth = font.width(state);
			int stateColor = textColor == Theme.TEXT ? Theme.LABEL : textColor;
			graphics.text(font, state, x + width - MARGIN - 1 - stateWidth, y + (height - 8) / 2, stateColor, false);
			space -= stateWidth + ICON_GAP;
		}
		int iconWidth = icon.isEmpty() || textWidth + ICON + ICON_GAP > space ? 0 : ICON + ICON_GAP;
		if (textWidth > space) {
			// Too long even without the icon: the game scrolls it.
			extractScrollingStringOverContents(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE), getMessage(), MARGIN);
			return;
		}
		int start = nav ? x + 7 : !state.isEmpty() ? x + MARGIN + 1 : x + (width - iconWidth - textWidth) / 2;
		if (iconWidth > 0) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(start, y + (height - ICON) / 2f);
			graphics.pose().scale(ICON / 16f, ICON / 16f);
			graphics.fakeItem(icon, 0, 0);
			graphics.pose().popMatrix();
		}
		int color = nav && !selected ? Theme.LABEL : textColor;
		graphics.text(font, getMessage(), start + iconWidth, y + (height - 8) / 2, color, false);
	}
}
