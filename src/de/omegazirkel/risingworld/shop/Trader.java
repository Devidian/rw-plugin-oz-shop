package de.omegazirkel.risingworld.shop;

/** Persisted Shop-owned identity for one non-player trader. */
public record Trader(long npcId, String name, String createdBy, long createdAt, String systemOffersFile,
        boolean pluginShopEnabled, int factionId, String currency) {
    public Trader(long npcId, String name, String createdBy, long createdAt, String systemOffersFile,
            boolean pluginShopEnabled, int factionId) {
        this(npcId, name, createdBy, createdAt, systemOffersFile, pluginShopEnabled, factionId, null);
    }

    public Trader {
        name = name == null ? "" : name.trim();
        createdBy = createdBy == null ? "" : createdBy.trim();
        systemOffersFile = systemOffersFile == null ? "" : systemOffersFile.trim();
        factionId = Math.max(0, factionId);
    }

    public Trader(long npcId, String name, String createdBy, long createdAt, String systemOffersFile,
            boolean pluginShopEnabled) {
        this(npcId, name, createdBy, createdAt, systemOffersFile, pluginShopEnabled, 0);
    }

    public String accountId() {
        return "trader::" + npcId;
    }

    public String economyScope() {
        return "trader:" + npcId;
    }
}
