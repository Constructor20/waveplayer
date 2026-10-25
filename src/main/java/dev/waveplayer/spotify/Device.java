package dev.waveplayer.spotify;

public record Device(String id, String name, String type, boolean active, int volume) {
	public String typeLabel() {
		if (type == null || type.isBlank()) return "DEVICE";
		return type.replace('_', ' ').toUpperCase();
	}

	public String detail() {
		String label = typeLabel();
		return volume > 0 ? label + " · " + volume + "%" : label;
	}
}
