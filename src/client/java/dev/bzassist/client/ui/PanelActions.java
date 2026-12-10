package dev.bzassist.client.ui;

import dev.bzassist.client.chat.Chat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** What panel rows and material lines do: open the Bazaar or copy a command/list. */
public final class PanelActions {
	private PanelActions() {
	}

	public static void openBazaar(String item) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();

		if (connection == null || item == null || item.isBlank()) {
			return;
		}

		connection.sendCommand("bz " + item);
	}

	/** Copies {@code /bz <material>} so the player can paste it into chat. */
	public static void copyCommand(String item) {
		if (item == null || item.isBlank()) {
			return;
		}

		setClipboard("/bz " + item);
		Chat.success("Copied /bz " + item);
	}

	/** Copies an Auction House item name for the auction search box. */
	public static void copyName(String item) {
		if (item == null || item.isBlank()) {
			return;
		}

		setClipboard(item);
		Chat.success("Copied " + item);
	}

	public static void copyShoppingList(String list) {
		if (list == null || list.isBlank()) {
			return;
		}

		setClipboard(list);
		Chat.success("Forge shopping list copied");
	}

	private static void setClipboard(String value) {
		Minecraft minecraft = Minecraft.getInstance();

		if (minecraft.keyboardHandler != null) {
			minecraft.keyboardHandler.setClipboard(value);
		}
	}
}
