package de.omegazirkel.risingworld.shop;

public class ShopZone {
    private final long areaId;
    private final String areaName;
    private final String createdBy;
    private final long createdAt;
    private final int systemShop;
    private final int pluginShop;
    private final String systemOffersFile;
    private final String currency;

    public ShopZone(long areaId, String areaName, String createdBy, long createdAt) {
        this(areaId, areaName, createdBy, createdAt, -1, "");
    }

    public ShopZone(long areaId, String areaName, String createdBy, long createdAt, int systemShop) {
        this(areaId, areaName, createdBy, createdAt, systemShop, "");
    }

    public ShopZone(long areaId, String areaName, String createdBy, long createdAt, int systemShop,
            String systemOffersFile) {
        this(areaId, areaName, createdBy, createdAt, systemShop, -1, systemOffersFile);
    }

    public ShopZone(long areaId, String areaName, String createdBy, long createdAt, int systemShop,
            int pluginShop, String systemOffersFile) {
        this(areaId, areaName, createdBy, createdAt, systemShop, pluginShop, systemOffersFile, null);
    }

    public ShopZone(long areaId, String areaName, String createdBy, long createdAt, int systemShop,
            int pluginShop, String systemOffersFile, String currency) {
        this.currency = currency;
        this.areaId = areaId;
        this.areaName = areaName == null ? "" : areaName.trim();
        this.createdBy = createdBy == null ? "" : createdBy.trim();
        this.createdAt = createdAt;
        this.systemShop = normalizeMode(systemShop);
        this.pluginShop = normalizeMode(pluginShop);
        this.systemOffersFile = systemOffersFile == null ? "" : systemOffersFile.trim();
    }

    /** Null means inherit. A blank assignment explicitly follows the current Wallet default. */
    public static String currencyFor(String traderCurrency, String zoneCurrency, String legacyCurrency,
            String defaultCurrency) {
        String assignment = traderCurrency != null ? traderCurrency
                : zoneCurrency != null ? zoneCurrency : legacyCurrency;
        return assignment == null || assignment.isBlank() ? defaultCurrency : assignment;
    }

    public String getCurrency() { return currency; }

    public long getAreaId() { return areaId; }
    public String getAreaName() { return areaName; }
    public String getCreatedBy() { return createdBy; }
    public long getCreatedAt() { return createdAt; }
    public int getSystemShop() { return systemShop; }
    public int getPluginShop() { return pluginShop; }
    public String getSystemOffersFile() { return systemOffersFile; }

    public boolean systemShopEnabled(boolean globalEnabled) {
        return systemShop == -1 ? globalEnabled : systemShop == 1;
    }

    public boolean pluginShopEnabled(boolean globalEnabled) {
        return pluginShop == -1 ? globalEnabled : pluginShop == 1;
    }

    public static int normalizeMode(int mode) {
        if (mode < -1) {
            return -1;
        }
        if (mode > 1) {
            return 1;
        }
        return mode;
    }
}
