package dev.bzassist.client.ui;

/** One forge input, kept separate from the recipe so the panel can show and copy it. */
public record ForgeMaterial(String id, String name, int qty, boolean auction) {
	public ForgeMaterial(String id, String name, int qty) {
		this(id, name, qty, false);
	}
}
