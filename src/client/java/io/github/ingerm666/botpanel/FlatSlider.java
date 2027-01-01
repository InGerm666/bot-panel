package io.github.ingerm666.botpanel;

import java.util.function.DoubleConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A dark slider that snaps to useful values. The choice only counts once the mouse is let go. */
final class FlatSlider extends AbstractSliderButton {
	private static final int HANDLE = 4;

	private final String name;
	private final String unit;
	private final double[] stops;
	private final DoubleConsumer onChosen;
	private double current;
	private double chosen;

	FlatSlider(int x, int y, int width, int height, String name, String unit, double[] stops, double current, DoubleConsumer onChosen) {
		super(x, y, width, height, Component.empty(), 0);
		this.name = name;
		this.unit = unit;
		this.stops = stops;
		this.onChosen = onChosen;
		show(current);
	}

	/** Shows a value from elsewhere, which may lie between two stops. */
	void show(double number) {
		current = number;
		chosen = number;
		value = place(number);
		updateMessage();
	}

	static String text(double number) {
		return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(Math.round(number * 100) / 100.0);
	}

	private double place(double number) {
		int last = stops.length - 1;
		for (int i = 0; i < last; i++) {
			if (number < stops[i + 1]) {
				return Math.max(0, (i + (number - stops[i]) / (stops[i + 1] - stops[i])) / last);
			}
		}
		return 1;
	}

	@Override
	protected void updateMessage() {
		setMessage(Component.literal(name + " " + text(current) + unit));
	}

	@Override
	protected void applyValue() {
		current = stops[(int) Math.round(value * (stops.length - 1))];
		value = place(current);
	}

	private void choose() {
		if (current != chosen) {
			chosen = current;
			onChosen.accept(current);
		}
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		super.onRelease(event);
		choose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (!event.isLeft() && !event.isRight()) {
			return false;
		}
		double at = value * (stops.length - 1);
		double next = event.isLeft() ? Math.ceil(at - 1e-6) - 1 : Math.floor(at + 1e-6) + 1;
		value = Math.clamp(next / (stops.length - 1), 0, 1);
		applyValue();
		updateMessage();
		choose();
		return true;
	}

	@Override
	public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		int x = getX();
		int y = getY();
		int handle = x + (int) Math.round(value * (width - HANDLE));
		graphics.fill(x, y, x + width, y + height, isHovered() ? Theme.BUTTON_HOVER : Theme.BUTTON);
		graphics.fill(x, y, handle, y + height, Theme.PRIMARY);
		graphics.fill(handle, y, handle + HANDLE, y + height, Theme.ACCENT);
		if (isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
			graphics.outline(x, y, width, height, Theme.ACCENT);
		}
		Font font = Minecraft.getInstance().font;
		graphics.text(font, getMessage(), x + (width - font.width(getMessage())) / 2, y + (height - 8) / 2, Theme.TEXT, false);
		handleCursor(graphics);
	}
}
