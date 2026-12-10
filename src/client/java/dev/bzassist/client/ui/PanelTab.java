package dev.bzassist.client.ui;

/** The five live lists in the flip panel. */
public enum PanelTab {
	BAZAAR("Bazaar"),
	FORGE("Forge"),
	NPC("NPC"),
	CRAFT("Craft"),
	SHOP("Shop");

	private final String label;

	PanelTab(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
