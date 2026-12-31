package de.omegazirkel.risingworld.shop.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import de.omegazirkel.risingworld.Shop;
import de.omegazirkel.risingworld.OZTools;
import de.omegazirkel.risingworld.shop.ShopEconomyStore;
import de.omegazirkel.risingworld.shop.ShopErrorCode;
import de.omegazirkel.risingworld.shop.FactionTraderBridge;
import de.omegazirkel.risingworld.shop.ShopPlayerPreferences;
import de.omegazirkel.risingworld.shop.ShopItemNames;
import de.omegazirkel.risingworld.shop.ShopOffer;
import de.omegazirkel.risingworld.shop.ShopOfferIcons;
import de.omegazirkel.risingworld.shop.ShopPurchaseResult;
import de.omegazirkel.risingworld.shop.ShopService;
import de.omegazirkel.risingworld.shop.ShopStockMode;
import de.omegazirkel.risingworld.shop.ShopZone;
import de.omegazirkel.risingworld.shop.SystemOfferEditor;
import de.omegazirkel.risingworld.shop.Trader;
import de.omegazirkel.risingworld.shop.WalletBridge;
import de.omegazirkel.risingworld.tools.Colors;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.ui.AdvancedButtonFactory;
import de.omegazirkel.risingworld.tools.ui.AdvancedButton;
import de.omegazirkel.risingworld.tools.ui.Dropdown;
import de.omegazirkel.risingworld.tools.ui.DropdownOption;
import de.omegazirkel.risingworld.tools.ui.ItemSlot;
import de.omegazirkel.risingworld.tools.ui.OZUIElement;
import de.omegazirkel.risingworld.tools.ui.BasePluginOverlayWithTabs;
import de.omegazirkel.risingworld.tools.ui.AssetManager;
import de.omegazirkel.risingworld.tools.ui.table.TableCell;
import de.omegazirkel.risingworld.tools.ui.table.TableRow;
import de.omegazirkel.risingworld.tools.ui.table.TableScrollView;
import net.risingworld.api.objects.Area;
import net.risingworld.api.objects.Inventory;
import net.risingworld.api.objects.Inventory.SlotType;
import net.risingworld.api.objects.Item;
import net.risingworld.api.objects.Player;
import net.risingworld.api.World;
import net.risingworld.api.assets.TextureAsset;
import net.risingworld.api.ui.UILabel;
import net.risingworld.api.ui.MessageBoxButtons;
import net.risingworld.api.ui.UITarget;
import net.risingworld.api.ui.UIElement;
import net.risingworld.api.ui.UIScrollView;
import net.risingworld.api.ui.UIScrollView.ScrollViewMode;
import net.risingworld.api.ui.UITextField;
import net.risingworld.api.ui.style.Align;
import net.risingworld.api.ui.style.DisplayStyle;
import net.risingworld.api.ui.style.FlexDirection;
import net.risingworld.api.ui.style.Font;
import net.risingworld.api.ui.style.Justify;
import net.risingworld.api.ui.style.Pivot;
import net.risingworld.api.ui.style.Position;
import net.risingworld.api.ui.style.ScaleMode;
import net.risingworld.api.ui.style.TextAnchor;
import net.risingworld.api.ui.style.Unit;
import net.risingworld.api.ui.style.Wrap;
import net.risingworld.api.Timer;

// TODO: refactor -> extend new BasePluginOverlayWithTabs from Tools to reduce code here
public class ShopOverlay extends BasePluginOverlayWithTabs {
    private static final int PANEL_HEIGHT = 680;
    private static final int BODY_HEIGHT = 520;
    private static final int TABLE_BODY_HEIGHT = 420;
    private static final int SYSTEM_LIST_HEIGHT = 390;
    private static final int SYSTEM_OPTIONS_HEIGHT = BODY_HEIGHT - SYSTEM_LIST_HEIGHT - 1;
    private static final int SYSTEM_OPTIONS_Y = SYSTEM_LIST_HEIGHT + 0;
    protected static String titleLabelKey = "tc.shop.ui.title";
    protected static String descLabelKey = "tc.shop.ui.subtitle";

    private final Shop plugin;
    private final Player player;
    private final I18n t;
    private final Colors c = Colors.getInstance();
    private Tab activeTab = Tab.SYSTEM;
    private final WalletBridge walletBridge;
    private Trader trader;
    private Timer economyCountdownTimer;
    private Timer inventoryRefreshTimer;
    private ShopZone pendingRemoveZone;
    private boolean pendingResetZoneStocks;
    private ShopOffer selectedSystemOffer;
    private OZUIElement systemOptions;
    private ItemSlot selectedSystemSlot;
    private OZUIElement systemOfferList;
    private List<ShopOffer> systemOffers = List.of();
    private List<ShopOffer> visibleSystemOffers = List.of();
    private String systemOffersEmptyText;
    private List<InventoryStack> lastInventory = List.of();
    private String systemAmountDraft;
    private UITextField selectedSystemAmountField;
    private UITextField zoneNameField;
    private UITextField zoneOfferFileField;
    private String zoneNameDraft = "";
    private String zoneOfferFileDraft = "";
    private ShopOffer selectedSystemEffectiveOffer;
    private UILabel selectedSystemBuyPreviewLabel;
    private UILabel selectedSystemSellPreviewLabel;
    private UILabel selectedSystemStatusLabel;
    private AdvancedButton selectedSystemBuyButton;
    private AdvancedButton selectedSystemSellButton;
    private int selectedSystemInventoryAmount;
    private String systemOfferFilter = "";
    private OfferAction tradingMode = OfferAction.BUY;
    private boolean showAllSystemOffers;

    private record InventoryStack(short type, int variant, String name, int count) {
        static InventoryStack of(Item item) {
            String name = switch (item) {
                case Item.ObjectItem object -> object.getObjectName();
                case Item.ConstructionItem construction -> construction.getConstructionName();
                case Item.ClothingItem clothing -> clothing.getClothingName();
                default -> item.getName();
            };
            return new InventoryStack(item.getTypeID(), item.getVariant(), name, item.getStack());
        }
    }

    private enum Tab {
        SYSTEM,
        PLUGIN,
        ZONE,
        ADMIN
    }

    public ShopOverlay(Shop plugin, Player player) {
        this(plugin, player, null);
    }

    public ShopOverlay(Shop plugin, Player player, Trader trader) {
        super(player, closed -> closed.deleteAttribute("oz.shop.ui.overlay"));
        this.plugin = plugin;
        this.player = player;
        this.trader = trader;
        this.showAllSystemOffers = ShopPlayerPreferences.showAllSystemOffers(player.getDbID());
        this.walletBridge = new WalletBridge(plugin);
        this.t = I18n.getInstance(plugin);
        setPivot(Pivot.UpperLeft);
        setSize(100, 100, true);
        setBackgroundColor(ShopTheme.color("shop.backdrop", 0x00000066));
        rebuild();
    }

    @Override
    protected I18n t() {
        return t;
    }

    @Override
    protected float panelHeightPixels() {
        return PANEL_HEIGHT;
    }

    @Override
    protected float bodyHeightPixels() {
        return BODY_HEIGHT;
    }

    @Override
    protected String titleText() {
        return trader == null ? t.get(titleLabelKey, player)
                : t.get(trader.factionId() > 0 ? "tc.shop.trader.ui.faction.title" : "tc.shop.trader.ui.title", player)
                        .replace("PH_TRADER", trader.name());
    }

    @Override
    protected String descriptionText() {
        return trader == null ? t.get(descLabelKey, player)
                : trader.factionId() > 0
                        ? t.get("tc.shop.trader.ui.faction.subtitle", player)
                                .replace("PH_FACTION", factionNameForHeader())
                        : t.get("tc.shop.trader.ui.subtitle", player);
    }

    private String factionNameForHeader() {
        String name = new FactionTraderBridge(plugin).factionName(trader.factionId());
        return name == null ? "#" + trader.factionId() : name;
    }

    @Override
    protected String legendText() {
        return "";
    }

    @Override
    protected void rebuild() {
        stopEconomyCountdown();
        stopInventoryRefresh();
        systemOfferList = null;
        if (trader == null && (activeTab == Tab.SYSTEM || activeTab == Tab.PLUGIN) && !plugin.isShopAvailableFor(player)) {
            activeTab = player.isAdmin() ? Tab.ADMIN : Tab.SYSTEM;
        }
        if (trader == null && activeTab == Tab.SYSTEM && !plugin.isSystemShopAvailableFor(player)
                && plugin.isPluginShopAvailableFor(player)) activeTab = Tab.PLUGIN;
        if (trader == null && activeTab == Tab.PLUGIN && !plugin.isPluginShopAvailableFor(player)
                && plugin.isSystemShopAvailableFor(player)) activeTab = Tab.SYSTEM;
        if (activeTab == Tab.ZONE && (trader == null
                ? !player.isAdmin() || !plugin.isInValidArea(player)
                : !player.isAdmin() && !plugin.canManageTrader(player, trader))) {
            activeTab = player.isAdmin() ? Tab.ADMIN : Tab.SYSTEM;
        }
        selectedSystemAmountField = null;
        zoneNameField = null;
        zoneOfferFileField = null;
        selectedSystemEffectiveOffer = null;
        selectedSystemBuyPreviewLabel = null;
        selectedSystemSellPreviewLabel = null;
        selectedSystemStatusLabel = null;
        selectedSystemBuyButton = null;
        selectedSystemSellButton = null;
        selectedSystemInventoryAmount = 0;
        super.rebuild();
        setupEconomyCountdown();
        List<ShopOffer> system = trader != null ? plugin.listTraderSystemOffers(trader)
                : plugin.isSystemShopAvailableFor(player) ? plugin.listSystemOffers(player) : List.of();
        List<ShopOffer> plugins = (trader == null ? plugin.isPluginShopAvailableFor(player) : trader.pluginShopEnabled())
                ? plugin.listPluginOffers(player, trader) : List.of();
        setupWalletBalanceBar(system, plugins);
        setupBody(system, plugins);
        setupRemoveConfirmation();
        setupZoneStockResetConfirmation();
    }

    private void setupHeader() {
        UILabel title = new UILabel(trader == null ? t.get(titleLabelKey, player)
                : t.get("tc.shop.trader.ui.title", player).replace("PH_TRADER", trader.name()));
        title.setFontColor(ShopTheme.color("shop.text", 0xFFFFFFFF));
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(24, 18, false);
        title.setFont(Font.DefaultBold);
        title.setFontSize(24);
        panel.addChild(title);

        UILabel subtitle = new UILabel(trader == null ? t.get(descLabelKey, player)
                : t.get("tc.shop.trader.ui.subtitle", player));
        subtitle.setFontColor(ShopTheme.color("shop.text", 0xFFFFFFFF));
        subtitle.setPivot(Pivot.UpperLeft);
        subtitle.setPosition(24, 52, false);
        subtitle.setFont(Font.Default);
        subtitle.setFontSize(12);
        panel.addChild(subtitle);
        OZUIElement closeButton = new OZUIElement();
        closeButton.setTextTooltip(I18n.getInstance(OZTools.name).get("tc.btn.close", uiPlayer));
        closeButton.setPivot(Pivot.UpperRight);
        closeButton.style.position.set(Position.Absolute);
        closeButton.style.right.set(18, Unit.Pixel);
        closeButton.style.top.set(18, Unit.Pixel);
        closeButton.setSize(34, 34, false);
        closeButton.setBorder(1);
        closeButton.setBorderColor(ShopTheme.color("shop.closeBorder", 0xF2BF3F89));
        closeButton.setBorderEdgeRadius(4, false);
        closeButton.setBackgroundColor(ShopTheme.color("shop.closeBackground", 0x1E1914E5));
        closeButton.setHoverBackgroundColor(ShopTheme.color("shop.closeHover", 0x611F1AF2));
        closeButton.setClickable(true);
        closeButton.setClickAction(event -> close());
        UILabel closeLabel = label("X", 18, Font.DefaultBold);
        closeLabel.setPivot(Pivot.MiddleCenter);
        closeLabel.setPosition(50, 50, true);
        closeLabel.setSize(100, 100, true);
        closeLabel.setTextAlign(TextAnchor.MiddleCenter);
        closeButton.addChild(closeLabel);
        panel.addChild(closeButton);
        setupEconomyCountdown();
    }

    private void setupEconomyCountdown() {
        if (trader != null && trader.factionId() > 0 || trader == null && !plugin.isSystemShopAvailableFor(player)) return;
        UILabel countdown = label(economyCountdownText(), 18, Font.DefaultBold);
        OZUIElement entry = new OZUIElement();
        entry.setPivot(Pivot.UpperRight); entry.style.position.set(Position.Absolute);
        entry.style.right.set(60, Unit.Pixel); entry.style.top.set(18, Unit.Pixel); entry.setSize(270, 34, false);
        entry.setBackgroundColor(ShopTheme.color("shop.balanceBackground", 0x1414148C)); entry.setBorder(1);
        entry.setBorderColor(ShopTheme.color("shop.balanceBorder", 0xF2BF3F7A)); entry.setBorderEdgeRadius(4, false);
        countdown.setPivot(Pivot.MiddleCenter); countdown.setPosition(50, 50, true); countdown.setSize(100, 100, true);
        countdown.setTextAlign(TextAnchor.MiddleCenter); entry.addChild(countdown); panel.addChild(entry);
        if (player.isAdmin()) {
            AdvancedButton trigger = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.run.economy.tick", player),
                    event -> plugin.forceEconomyTick(player, trader));
            trigger.setPivot(Pivot.UpperRight); trigger.style.position.set(Position.Absolute);
            // Keep this independent action outside the countdown container.
            trigger.style.right.set(520, Unit.Pixel); trigger.style.top.set(18, Unit.Pixel); trigger.setSize(120, 34, false);
            trigger.setBorderEdgeRadius(3, false); styleResetButton(trigger); panel.addChild(trigger);
        }
        economyCountdownTimer = new Timer(1f, 1f, -1, () -> countdown.setText(economyCountdownText()));
        economyCountdownTimer.start();
    }

    private String economyCountdownText() {
        // The countdown represents the scope cadence. Per-offer movements are
        // deliberately not used here, otherwise an immediate scope tick stays hidden.
        long next = plugin.nextEconomyTickAt(trader);
        long remaining = Math.max(0L, next - System.currentTimeMillis()) / 1000L;
        return t.get("tc.shop.ui.next.stock.tick", player).replace("PH_TIME", String.format(Locale.ROOT,
                "%02d:%02d:%02d", remaining / 3600L, (remaining / 60L) % 60L, remaining % 60L));
    }

    private void stopEconomyCountdown() {
        if (economyCountdownTimer != null && !economyCountdownTimer.isKilled()) economyCountdownTimer.kill();
        economyCountdownTimer = null;
    }

    @Override
    protected void setupTabs() {
        boolean playerShopAvailable = trader != null || plugin.isShopAvailableFor(player);
        int adminX = 24;
        if (playerShopAvailable) {
            boolean systemVisible = trader != null || plugin.isSystemShopAvailableFor(player);
            boolean pluginVisible = trader == null ? plugin.isPluginShopAvailableFor(player) : trader.pluginShopEnabled();
            if (systemVisible) panel.addChild(tab(t.get(trader == null ? "tc.shop.ui.tab.system" : "tc.shop.trader.ui.tab.system", player), 24, 86, 170, Tab.SYSTEM));
            if (pluginVisible) panel.addChild(tab(t.get("tc.shop.ui.tab.plugin", player), systemVisible ? 194 : 24, 86, 170, Tab.PLUGIN));
            adminX = 24 + (systemVisible ? 170 : 0) + (pluginVisible ? 170 : 0);
        }
        if (trader != null && (player.isAdmin() || plugin.canManageTrader(player, trader))) {
            panel.addChild(tab(t.get("tc.shop.trader.ui.tab.settings", player), adminX, 86, 170, Tab.ZONE));
            if (trader.factionId() == 0) panel.addChild(tab(t.get("tc.shop.trader.ui.tab.admin", player), adminX + 170, 86, 170, Tab.ADMIN));
        } else if (player.isAdmin() && trader == null) {
            if (plugin.isInValidArea(player)) {
                panel.addChild(tab(t.get("tc.shop.ui.tab.zone", player), adminX, 86, 170, Tab.ZONE));
                panel.addChild(tab(t.get("tc.shop.ui.tab.admin", player), adminX + 170, 86, 170, Tab.ADMIN));
            } else {
                panel.addChild(tab(t.get("tc.shop.ui.tab.admin", player), adminX, 86, 170, Tab.ADMIN));
            }
        }
    }

    private OZUIElement tab(String text, float x, float y, float width, Tab tab) {
        OZUIElement button = new OZUIElement();
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(x, y, false);
        button.setSize(width, 38, false);
        button.setBorder(1);
        button.setBorderEdgeRadius(4, false);
        button.setClickable(true);
        button.setClickAction(event -> {
            activeTab = tab;
            if (activeTab != Tab.SYSTEM) {
                selectedSystemOffer = null;
                systemAmountDraft = null;
            }
            rebuild();
        });
        boolean adminTab = tab == Tab.ADMIN || tab == Tab.ZONE;
        button.setHoverBackgroundColor(adminTab
                ? ShopTheme.color("shop.buttonOrangeHover", 0xA85B10F5)
                : ShopTheme.color("shop.buttonGoldHover", 0xA07016F5));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonHoverBorder", 0xF2C766DD));
        button.setHoverBorderWidth(1);
        if (adminTab && activeTab == tab) {
            button.setBackgroundColor(ShopTheme.color("shop.adminTabActive", 0x301907EA));
            button.setBorderColor(ShopTheme.color("shop.adminTabActiveBorder", 0xFF7A1EDB));
        } else if (adminTab) {
            button.setBackgroundColor(ShopTheme.color("shop.adminTabInactive", 0x28110793));
            button.setBorderColor(ShopTheme.color("shop.adminTabInactiveBorder", 0xFF7A1E6B));
        } else if (activeTab == tab) {
            button.setBackgroundColor(ShopTheme.color("shop.tabActive", 0x141414D6));
            button.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC));
        } else {
            button.setBackgroundColor(ShopTheme.color("shop.tabInactive", 0x19191960));
            button.setBorderColor(ShopTheme.color("shop.tabInactiveBorder", 0xF2BF3F3D));
        }
        UILabel label = label(text, 15, Font.DefaultBold);
        label.setPivot(Pivot.MiddleCenter);
        label.setPosition(50, 50, true);
        label.setSize(100, 100, true);
        label.setTextAlign(TextAnchor.MiddleCenter);
        button.addChild(label);
        return button;
    }

    private void setupBody(List<ShopOffer> system, List<ShopOffer> plugins) {
        body = new OZUIElement();
        body.setPivot(Pivot.UpperLeft);
        body.setPosition(24, 124, false);
        body.style.width.set(96, Unit.Percent);
        body.style.height.set(BODY_HEIGHT, Unit.Pixel);
        body.setBackgroundColor(ShopTheme.color("shop.balanceBackground", 0x1414148C));
        body.setBorder(1);
        body.setBorderColor(ShopTheme.color("shop.balanceBorder", 0xF2BF3F7A));
        body.setBorderEdgeRadius(4, false);
        panel.addChild(body);

        if (activeTab == Tab.ZONE) {
            if (trader != null) setupTraderSettings(); else setupZoneTab();
        } else if (trader == null && !plugin.isShopAvailableFor(player) && player.isAdmin()) {
            setupAdminTable();
        } else if (activeTab == Tab.SYSTEM) {
            if (trader != null || plugin.isSystemShopAvailableFor(player)) {
                setupSystemShop(system,
                        t.get(trader == null ? "tc.shop.ui.empty.system" : "tc.shop.trader.ui.empty.system", player));
            } else {
                setupSystemShop(List.of(), t.get("tc.shop.system.disabled", player));
            }
        } else if (activeTab == Tab.PLUGIN) {
            setupOffers(plugins, t.get("tc.shop.ui.empty.plugin", player), OfferAction.BUY);
        } else {
            if (trader != null) setupTraderManagement(); else setupAdminTable();
        }
    }

    private void setupWalletBalanceBar(List<ShopOffer> system, List<ShopOffer> plugins) {
        var codes = java.util.stream.Stream.concat(system.stream(), plugins.stream())
                .filter(ShopOffer::isEnabled).map(ShopOffer::getCurrencyIdentifier)
                .filter(code -> !code.isBlank()).distinct().toList();
        if (codes.isEmpty()) return;
        String accountId = null;
        String heading = null;
        if (trader != null) {
            boolean faction = trader.factionId() > 0;
            accountId = faction ? new FactionTraderBridge(plugin).accountId(trader.factionId()) : trader.accountId();
            heading = t.get(faction ? "tc.shop.trader.ui.faction.account.label"
                    : "tc.shop.trader.ui.account.label", player);
        }
        UIElement balances = walletBridge.commerceBalances(player, panel, codes, accountId, heading);
        if (balances != null) panel.addChild(balances);
    }

    private String traderBalanceLabel(Trader value) {
        return plugin.traderBalance(value) + " " + plugin.traderCurrency(value);
    }

    enum OfferAction {
        BUY,
        SELL;

        long packagePrice(ShopOffer pricedOffer) {
            // Actions are player-facing, offer prices are merchant-facing.
            return this == BUY ? pricedOffer.getSellPrice() : pricedOffer.getBuyPrice();
        }

        boolean showsSystemOffer(boolean showAll, ShopOffer offer, ShopEconomyStore.EconomyState stock,
                java.util.function.BooleanSupplier owned) {
            if (!offer.isSystemOffer() || !offer.isEnabled()) return false;
            if (showAll) return true;
            if (this == SELL) return owned.getAsBoolean();
            return offer.getStockMode() == ShopStockMode.STATIC || !stock.limited() || stock.stock() >= offer.getAmount();
        }
    }

    private void setupOffers(List<ShopOffer> offers, String emptyText, OfferAction action) {
        if (ShopPlayerPreferences.LAYOUT_LIST.equals(ShopPlayerPreferences.layout(player))) {
            setupOfferTable(offers, emptyText, action);
            return;
        }
        setupOfferCards(offers, emptyText, action);
    }

    private void setupOfferTable(List<ShopOffer> offers, String emptyText, OfferAction action) {
        TableScrollView table = new TableScrollView(
                Arrays.asList(
                        t.get("tc.shop.ui.col.offer", player),
                        t.get("tc.shop.ui.col.price", player),
                        t.get("tc.shop.ui.col.source", player),
                        t.get("tc.shop.ui.col.action", player)),
                Arrays.asList(42f, 18f, 22f, 18f));
        table.setScrollBodyHeight(TABLE_BODY_HEIGHT);

        List<ShopOffer> enabled = offers.stream().filter(offer -> visibleForAction(offer, action)).toList();
        if (enabled.isEmpty()) {
            table.addRow(textOnlyRow(emptyText));
        } else {
            for (ShopOffer offer : enabled) {
                table.addRow(offerRow(offer, action));
            }
        }
        body.addChild(table);
    }

    private void setupOfferCards(List<ShopOffer> offers, String emptyText, OfferAction action) {
        UIScrollView scroll = new UIScrollView(ScrollViewMode.Vertical);
        scroll.setPivot(Pivot.UpperLeft);
        scroll.setPosition(0, 0, false);
        scroll.style.width.set(100, Unit.Percent);
        scroll.style.height.set(BODY_HEIGHT, Unit.Pixel);
        scroll.style.paddingLeft.set(12);
        scroll.style.paddingRight.set(12);
        scroll.style.paddingTop.set(12);
        scroll.style.paddingBottom.set(18);

        OZUIElement wrapper = new OZUIElement();
        wrapper.setPivot(Pivot.UpperLeft);
        wrapper.style.width.set(100, Unit.Percent);
        wrapper.style.height.set(100, Unit.Percent);
        wrapper.style.display.set(DisplayStyle.Flex);
        wrapper.style.flexDirection.set(FlexDirection.Row);
        wrapper.style.flexWrap.set(Wrap.Wrap);
        wrapper.style.alignContent.set(Align.FlexStart);
        wrapper.style.justifyContent.set(Justify.FlexStart);
        scroll.addChild(wrapper);

        List<ShopOffer> enabled = offers.stream().filter(offer -> visibleForAction(offer, action)).toList();
        if (enabled.isEmpty()) {
            UILabel empty = label(emptyText, 15, Font.Default);
            empty.setPivot(Pivot.UpperLeft);
            empty.setPosition(12, 12, false);
            empty.setSize(90, 40, true);
            empty.setTextWrap(true);
            wrapper.addChild(empty);
        } else {
            for (ShopOffer offer : enabled) {
                wrapper.addChild(offerCard(offer, action));
            }
        }
        body.addChild(scroll);
    }

    private void setupSystemShop(List<ShopOffer> offers, String emptyText) {
        systemOffers = offers.stream().filter(offer -> offer.isSystemOffer() && offer.isEnabled()).toList();
        systemOffersEmptyText = emptyText;
        setupSystemSearch();
        UIScrollView scroll = new UIScrollView(ScrollViewMode.Vertical);
        scroll.setPivot(Pivot.UpperLeft);
        scroll.setPosition(0, 44, false);
        scroll.style.width.set(100, Unit.Percent);
        scroll.style.height.set(SYSTEM_LIST_HEIGHT - 44, Unit.Pixel);
        scroll.style.paddingLeft.set(12);
        scroll.style.paddingRight.set(12);
        scroll.style.paddingTop.set(6);
        scroll.style.paddingBottom.set(6);
        scroll.style.borderBottomWidth.set(1);
        scroll.style.borderTopWidth.set(1);
        scroll.setBorderColor(ShopTheme.color("shop.balanceBorder", 0xF2BF3F7A));

        OZUIElement wrapper = new OZUIElement();
        wrapper.setPivot(Pivot.UpperLeft);
        wrapper.style.width.set(100, Unit.Percent);
        wrapper.style.height.set(100, Unit.Percent);
        wrapper.style.display.set(DisplayStyle.Flex);
        wrapper.style.flexDirection.set(FlexDirection.Row);
        wrapper.style.flexWrap.set(Wrap.Wrap);
        wrapper.style.alignContent.set(Align.FlexStart);
        wrapper.style.justifyContent.set(Justify.FlexStart);
        scroll.addChild(wrapper);

        systemOfferList = wrapper;
        body.addChild(scroll);
        systemOptions = systemOptionsPanel();
        body.addChild(systemOptions);
        refreshSystemOfferList();
        if (!systemOffers.isEmpty()) startInventoryRefresh();
    }

    private void refreshSystemOfferList() {
        if (systemOfferList == null) return;
        List<Item> items = inventoryItems();
        lastInventory = items.stream().map(InventoryStack::of).toList();
        renderSystemOfferList(items);
    }

    private void renderSystemOfferList(List<Item> items) {
        systemOfferList.removeAllChilds();
        selectedSystemSlot = null;
        List<ShopOffer> visible = new ArrayList<>();
        for (ShopOffer offer : systemOffers) {
            if (!matchesSystemOfferFilter(offer)) continue;
            ShopOffer displayOffer = plugin.configuredSystemOffer(player, offer);
            ShopEconomyStore.EconomyState stock = economyStateFor(displayOffer);
            if (!tradingMode.showsSystemOffer(showAllSystemOffers, displayOffer, stock,
                    () -> items.stream().anyMatch(item -> matchesInventoryItem(item, displayOffer)))) continue;
            visible.add(offer);
            systemOfferList.addChild(systemOfferCard(offer, displayOffer, stock));
        }
        visibleSystemOffers = List.copyOf(visible);

        if (selectedSystemOffer != null && selectedSystemSlot == null) {
            selectedSystemOffer = null;
            systemAmountDraft = null;
        }
        if (visibleSystemOffers.isEmpty()) {
            UILabel empty = label(systemOffers.isEmpty() ? systemOffersEmptyText : t.get("tc.shop.ui.empty.filter", player),
                    15, Font.Default);
            empty.setPivot(Pivot.UpperLeft);
            empty.setPosition(12, 12, false);
            empty.setSize(90, 40, true);
            empty.setTextWrap(true);
            systemOfferList.addChild(empty);
        }
        refreshSystemOptions();
    }

    private void startInventoryRefresh() {
        inventoryRefreshTimer = new Timer(1f, 1f, -1, () -> {
            if (player.getAttribute("oz.shop.ui.overlay") != this) {
                stopInventoryRefresh();
                return;
            }
            if (tradingMode != OfferAction.SELL && selectedSystemOffer == null) return;
            List<Item> items = inventoryItems();
            List<InventoryStack> inventory = items.stream().map(InventoryStack::of).toList();
            if (inventory.equals(lastInventory)) return;
            lastInventory = inventory;
            if (tradingMode == OfferAction.SELL && !showAllSystemOffers) renderSystemOfferList(items);
            else refreshSystemOptions();
        });
        inventoryRefreshTimer.start();
    }

    private void stopInventoryRefresh() {
        if (inventoryRefreshTimer != null && !inventoryRefreshTimer.isKilled()) inventoryRefreshTimer.kill();
        inventoryRefreshTimer = null;
    }

    private void setupSystemSearch() {
        UILabel label = label(t.get("tc.shop.ui.search", player), 14, Font.Default);
        label.setPivot(Pivot.UpperLeft);
        label.setPosition(12, 12, false);
        label.setSize(72, 26, false);
        body.addChild(label);

        UITextField searchField = textField(systemOfferFilter);
        searchField.setPivot(Pivot.UpperLeft);
        searchField.setPosition(84, 8, false);
        searchField.setSize(214, 30, false);
        searchField.setMaxCharacters(80);
        body.addChild(searchField);

        AdvancedButton apply = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.search.apply", player), event -> {
            searchField.getCurrentText(player, text -> {
                systemOfferFilter = text == null ? "" : text.trim();
                refreshSystemOfferList();
            });
        });
        apply.setPivot(Pivot.UpperLeft);
        apply.setPosition(310, 8, false);
        apply.setSize(92, 30, false);
        body.addChild(apply);

        AdvancedButton clear = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.search.clear", player), event -> {
            systemOfferFilter = "";
            searchField.setText("");
            refreshSystemOfferList();
        });
        clear.setPivot(Pivot.UpperLeft);
        clear.setPosition(414, 8, false);
        clear.setSize(92, 30, false);
        body.addChild(clear);

        AdvancedButton mode = AdvancedButtonFactory.defaultButton(tradingModeLabel(), button -> {
            tradingMode = tradingMode == OfferAction.BUY ? OfferAction.SELL : OfferAction.BUY;
            rebuild();
        });
        mode.setPivot(Pivot.UpperLeft);
        mode.setPosition(518, 8, false);
        mode.setSize(148, 30, false);
        body.addChild(mode);

        AdvancedButton showAll = AdvancedButtonFactory.defaultButton(
                t.get(showAllSystemOffers ? "tc.shop.ui.trading.all.active" : "tc.shop.ui.trading.all", player), event -> {
                    ShopPlayerPreferences.setShowAllSystemOffers(player.getDbID(), !showAllSystemOffers);
                    showAllSystemOffers = !showAllSystemOffers;
                    rebuild();
                });
        showAll.setPivot(Pivot.UpperLeft);
        showAll.setPosition(676, 8, false);
        showAll.setSize(124, 30, false);
        if (showAllSystemOffers) {
            showAll.setBackgroundColor(ShopTheme.color("shop.inventoryFilterActive", 0x1E6628F4));
        }
        body.addChild(showAll);
        if (hasEditableOfferFile()) {
            AdvancedButton add = AdvancedButtonFactory.defaultButton(t.get("tc.shop.editor.add", player), event -> selectOfferToAdd());
            add.setPivot(Pivot.UpperLeft); add.setPosition(812, 8, false); add.setSize(180, 30, false);
            add.setBorderEdgeRadius(3, false);
            styleResetButton(add);
            body.addChild(add);
        }
    }

    private String tradingModeLabel() {
        String mode = t.get(tradingMode == OfferAction.BUY ? "tc.shop.ui.buy" : "tc.shop.ui.sell", player);
        return t.get("tc.shop.ui.trading.mode", player).replace("PH_MODE", mode);
    }

    private OZUIElement systemOfferCard(ShopOffer offer, ShopOffer displayOffer, ShopEconomyStore.EconomyState stock) {
        boolean selected = selectedSystemOffer != null && offer.getId().equalsIgnoreCase(selectedSystemOffer.getId());
        ShopOffer pricedOffer = trader == null ? plugin.dynamicEconomyOffer(player, displayOffer, 1)
                : plugin.dynamicTraderOffer(trader, displayOffer, 1);
        String buyPrice = cardPrice(pricedOffer, OfferAction.BUY);
        String sellPrice = cardPrice(pricedOffer, OfferAction.SELL);

        OZUIElement card = new OZUIElement();
        card.setPivot(Pivot.UpperLeft);
        card.setSize(116, 100, false);
        card.style.flexShrink.set(0);
        card.style.marginLeft.set(4);
        card.style.marginRight.set(4);
        card.style.marginTop.set(4);
        card.style.marginBottom.set(4);

        ItemSlot slot = new ItemSlot(116, 76);
        slot.setAbsolute();
        slot.setPivot(Pivot.UpperLeft);
        slot.setPosition(0, 0, false);
        slot.showCustom(ShopOfferIcons.resolve(player, displayOffer), stockCountLabel(displayOffer, stock),
                systemOfferTooltip(displayOffer, stock, buyPrice, sellPrice));
        slot.setClickable(true);
        applySystemCardStyle(slot, selected);
        slot.setClickAction(event -> {
            if (selectedSystemSlot != slot) {
                if (selectedSystemSlot != null) applySystemCardStyle(selectedSystemSlot, false);
                systemAmountDraft = null;
            }
            selectedSystemOffer = offer;
            selectedSystemSlot = slot;
            applySystemCardStyle(slot, true);
            refreshSystemOptions();
        });
        card.addChild(slot);

        boolean buying = tradingMode == OfferAction.BUY;
        UILabel price = label(buying ? buyPrice : sellPrice, 13, Font.DefaultBold);
        price.setPickable(false);
        price.setRichTextEnabled(false);
        price.setBackgroundColor(ShopTheme.color("shop.optionsBackground", 0x0F0F0CEA));
        price.setPivot(Pivot.UpperLeft);
        price.setPosition(0, 76, false);
        price.setSize(116, 24, false);
        price.setTextAlign(TextAnchor.MiddleCenter);
        price.setFontColor(priceColor(tradingMode));
        card.addChild(price);
        if (selected) selectedSystemSlot = slot;
        return card;
    }

    private String systemOfferTooltip(ShopOffer offer, ShopEconomyStore.EconomyState stock,
            String buyPrice, String sellPrice) {
        return String.join("\n",
                "<align=center><b>" + offerTitle(offer) + "</b></align>", "",
                "<align=left>" + t.get("tc.shop.ui.stock", player).replace("PH_STOCK",
                        "<b>" + stockLabel(offer, stock) + "</b>"),
                t.get("tc.shop.ui.stock.mode", player).replace("PH_MODE", stockModeLabel(offer.getStockMode())),
                sellLimitTooltip(offer), "",
                t.get("tc.shop.ui.trading.purchase", player).replace("PH_PRICE", tooltipPrice(sellPrice, OfferAction.SELL)),
                t.get("tc.shop.ui.trading.sale", player).replace("PH_PRICE", tooltipPrice(buyPrice, OfferAction.BUY))
                        + "</align>");
    }

    private static int priceColor(OfferAction action) {
        return action == OfferAction.BUY ? ShopTheme.color("shop.textAccent", 0xF2C766FF)
                : ShopTheme.color("shop.textPositive", 0x9FE2A0FF);
    }

    private static String tooltipPrice(String price, OfferAction action) {
        return String.format(Locale.ROOT, "<color=#%06X><b>%s</b></color>", priceColor(action) >>> 8, price);
    }

    private String stockCountLabel(ShopOffer offer, ShopEconomyStore.EconomyState stock) {
        return offer.getStockMode() == ShopStockMode.STATIC || !stock.limited()
                ? t.get("tc.shop.ui.stock.unlimited", player) : Long.toString(stock.stock());
    }

    private OZUIElement systemOptionsPanel() {
        OZUIElement options = new OZUIElement();
        options.setPivot(Pivot.UpperLeft);
        options.setPosition(0, SYSTEM_OPTIONS_Y, false);
        options.style.width.set(100, Unit.Percent);
        options.style.height.set(SYSTEM_OPTIONS_HEIGHT, Unit.Pixel);
        options.setPadding(12);
        options.setBackgroundColor(ShopTheme.color("shop.optionsBackground", 0x0F0F0CEA));
        // options.setBorder(1);
        // options.setBorderColor(0.95f, 0.75f, 0.25f, 0.34f);
        // options.setBorderEdgeRadius(4, false);
        options.style.borderBottomLeftRadius.set(4, Unit.Pixel);
        options.style.borderBottomRightRadius.set(4, Unit.Pixel);
        options.updateStyle();
        return options;
    }

    private void refreshSystemOptions() {
        systemOptions.removeAllChilds();
        renderSystemOptions(systemOptions, visibleSystemOffers);
    }

    private void renderSystemOptions(OZUIElement options, List<ShopOffer> enabled) {
        ShopOffer offer = selectedSystemOffer == null ? null
                : enabled.stream()
                        .filter(candidate -> candidate.getId().equalsIgnoreCase(selectedSystemOffer.getId()))
                        .findFirst()
                        .orElse(null);
        if (offer == null) {
            selectedSystemAmountField = null;
            selectedSystemEffectiveOffer = null;
            selectedSystemBuyPreviewLabel = null;
            selectedSystemSellPreviewLabel = null;
            selectedSystemStatusLabel = null;
            selectedSystemBuyButton = null;
            selectedSystemSellButton = null;
            selectedSystemInventoryAmount = 0;
            UILabel empty = label(t.get(trader == null ? "tc.shop.ui.options.empty" : "tc.shop.trader.ui.options.empty", player), 14, Font.Default);
            empty.setPivot(Pivot.UpperLeft);
            empty.setPosition(12, 12, false);
            empty.setSize(90, 26, true);
            options.addChild(empty);
            return;
        }
        ShopOffer effectiveOffer = plugin.configuredSystemOffer(player, offer);
        selectedSystemBuyButton = null;
        selectedSystemSellButton = null;

        UILabel title = label(offerTitle(effectiveOffer), 16, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(12, 10, false);
        title.setSize(260, 24, false);
        options.addChild(title);

        UILabel stock = label(t.get("tc.shop.ui.stock", player)
                .replace("PH_STOCK", stockLabel(effectiveOffer, economyStateFor(effectiveOffer))), 12, Font.Default);
        stock.setPivot(Pivot.UpperLeft);
        stock.setPosition(12, 36, false);
        stock.setSize(260, 20, false);
        stock.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF));
        options.addChild(stock);

        UILabel mode = label(t.get("tc.shop.ui.stock.mode", player)
                .replace("PH_MODE", stockModeLabel(effectiveOffer.getStockMode())), 11, Font.Default);
        mode.setPivot(Pivot.UpperLeft);
        mode.setPosition(12, 56, false);
        mode.setSize(260, 18, false);
        mode.setFontColor(ShopTheme.color("shop.textSecondary", 0xAFA89AFF));
        options.addChild(mode);

        if (effectiveOffer.usesPlayerSellLimits() || player.isAdmin()) {
            UILabel limits = label(t.get("tc.shop.ui.sell.limits", player)
                    .replace("PH_LIMITS", sellLimitLabel(effectiveOffer)), 11, Font.Default);
            limits.setPivot(Pivot.UpperLeft);
            limits.setPosition(12, 76, false);
            limits.setSize(260, 18, false);
            limits.setFontColor(ShopTheme.color("shop.textSecondary", 0xAFA89AFF));
            options.addChild(limits);
        }

        UILabel amountLabel = label(t.get("tc.shop.ui.amount", player), 13, Font.Default);
        amountLabel.setPivot(Pivot.UpperLeft);
        amountLabel.setPosition(292, 16, false);
        amountLabel.setSize(72, 24, false);
        options.addChild(amountLabel);

        String amountText = systemAmountDraft == null ? String.valueOf(effectiveOffer.getAmount()) : systemAmountDraft;
        UITextField amountField = textField(amountText);
        amountField.setPivot(Pivot.UpperLeft);
        amountField.setPosition(360, 12, false);
        amountField.setSize(92, 30, false);
        options.addChild(amountField);
        selectedSystemAmountField = amountField;
        selectedSystemEffectiveOffer = effectiveOffer;

        int quantity = quantityForAmount(effectiveOffer, amountText);
        String buyDisabled = buyDisabledReason(effectiveOffer, quantity);
        String sellDisabled = sellDisabledReason(effectiveOffer, quantity);
        String statusText = economyDisabledLabel(buyDisabled, sellDisabled);
        selectedSystemStatusLabel = label(statusText, 11, Font.Default);
        selectedSystemStatusLabel.setPivot(Pivot.UpperLeft);
        selectedSystemStatusLabel.setPosition(292, 82, false);
        selectedSystemStatusLabel.setSize(440, 18, false);
        selectedSystemStatusLabel.setFontColor(ShopTheme.color("shop.textNegative", 0xD89272FF));
        selectedSystemStatusLabel.setTextWrap(true);
        options.addChild(selectedSystemStatusLabel);

        // a container for buy and sale buttons
        OZUIElement optionActions = new OZUIElement();
        optionActions.setPivot(Pivot.UpperLeft);
        optionActions.setAbsolute();
        optionActions.setPosition(470, 0, false);
        optionActions.style.width.set(116, Unit.Pixel);
        optionActions.style.height.set(100, Unit.Percent);
        options.addChild(optionActions);

        if (effectiveOffer.canPlayerBuyFromSystem()) {
            AdvancedButton buy = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.buy.selected", player),
                    event -> executeSystemAction(effectiveOffer, amountField, false));
            buy.setPivot(Pivot.UpperLeft);
            buy.setPosition(0, 12, false);
            buy.setSize(116, 30, false);
            buy.setBorder(1);
            buy.setBorderEdgeRadius(3, false);
            selectedSystemBuyButton = buy;
            updateSelectedSystemBuyButton(amountText);
            optionActions.addChild(buy);
        }

        int inventoryAmount = inventoryAmount(effectiveOffer);
        selectedSystemInventoryAmount = inventoryAmount;
        UILabel inventory = label(t.get("tc.shop.ui.inventory", player)
                .replace("PH_AMOUNT", String.valueOf(inventoryAmount)), 12, Font.Default);
        inventory.setPivot(Pivot.UpperLeft);
        inventory.setPosition(292, 52, false);
        inventory.setSize(160, 22, false);
        inventory.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF));
        options.addChild(inventory);

        selectedSystemBuyPreviewLabel = label(
                systemBuyPreviewText(effectiveOffer, amountText),
                12, Font.DefaultBold);
        selectedSystemBuyPreviewLabel.setPivot(Pivot.UpperLeft);
        selectedSystemBuyPreviewLabel.setPosition(592, 17, false);
        selectedSystemBuyPreviewLabel.setSize(160, 20, false);
        selectedSystemBuyPreviewLabel.setFontColor(ShopTheme.color("shop.textAccent", 0xF2C766FF));
        options.addChild(selectedSystemBuyPreviewLabel);

        selectedSystemSellPreviewLabel = label(
                systemSellPreviewText(effectiveOffer, amountText),
                12, Font.DefaultBold);
        selectedSystemSellPreviewLabel.setPivot(Pivot.UpperLeft);
        selectedSystemSellPreviewLabel.setPosition(592, 57, false);
        selectedSystemSellPreviewLabel.setSize(160, 20, false);
        selectedSystemSellPreviewLabel.setFontColor(ShopTheme.color("shop.textPositive", 0x9FE2A0FF));
        options.addChild(selectedSystemSellPreviewLabel);

        if (effectiveOffer.canPlayerSellToSystem()) {
            AdvancedButton sell = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.sell.selected", player),
                    event -> executeSystemAction(effectiveOffer, amountField, true));

            selectedSystemSellButton = sell;
            updateSelectedSystemSellButton(amountText);
            optionActions.addChild(sell);
        }

        if (trader == null ? player.isAdmin() : plugin.canManageTrader(player, trader)) {
            addAdminEconomyDetails(options, effectiveOffer, economyStateFor(effectiveOffer));
        }
    }

    private void addAdminEconomyDetails(OZUIElement options, ShopOffer offer, ShopEconomyStore.EconomyState state) {
        int x = 784;
        UILabel heading = label(t.get("tc.shop.ui.admin.economy.title", player), 12, Font.DefaultBold);
        heading.setPivot(Pivot.UpperLeft);
        heading.setPosition(x, 6, false);
        heading.setSize(260, 18, false);
        heading.setFontColor(ShopTheme.color("shop.textAccent", 0xF2C766FF));
        options.addChild(heading);

        addAdminEconomyLine(options, x, 28, t.get("tc.shop.ui.admin.stocks", player)
                .replace("PH_STOCK", String.valueOf(state.stock()))
                .replace("PH_TARGET", String.valueOf(state.targetStock()))
                .replace("PH_LIMIT", String.valueOf(state.stockLimit())));
        addAdminEconomyLine(options, x, 46, t.get("tc.shop.ui.admin.mode", player)
                .replace("PH_MODE", stockModeLabel(offer.getStockMode())));
        addAdminEconomyLine(options, x, 64, t.get("tc.shop.ui.admin.drain", player)
                .replace("PH_PERCENT", String.valueOf(offer.getDrainPercent()))
                .replace("PH_MAX", String.valueOf(offer.getDrainMax())));
        addAdminEconomyLine(options, x, 82, t.get("tc.shop.ui.admin.restock", player)
                .replace("PH_MAX", String.valueOf(offer.getRestockMax())));
        if (trader == null || trader.factionId() == 0) {
            AdvancedButton reset = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.admin.reset.target", player),
                    event -> showResetStockConfirmation(offer, state));
            reset.setPivot(Pivot.UpperLeft);
            reset.setPosition(x + 286, 42, false);
            reset.setSize(180, 28, false);
            reset.setBorderEdgeRadius(3, false);
            styleResetButton(reset);
            options.addChild(reset);
        }
        if (hasEditableOfferFile()) {
            AdvancedButton edit = AdvancedButtonFactory.defaultButton(t.get("tc.shop.editor.edit", player), event -> showOfferEditor(offer));
            edit.setPivot(Pivot.UpperLeft); edit.setPosition(x + 286, 12, false); edit.setSize(180, 28, false); edit.setBorderEdgeRadius(3, false); styleResetButton(edit); options.addChild(edit);
            AdvancedButton moveUp = AdvancedButtonFactory.defaultButton(t.get("tc.shop.editor.order.up", player), event -> moveOffer(offer, -1));
            moveUp.setPivot(Pivot.UpperLeft); moveUp.setPosition(x + 472, 42, false); moveUp.setSize(88, 28, false); moveUp.setBorderEdgeRadius(3, false); styleResetButton(moveUp); options.addChild(moveUp);
            AdvancedButton moveDown = AdvancedButtonFactory.defaultButton(t.get("tc.shop.editor.order.down", player), event -> moveOffer(offer, 1));
            moveDown.setPivot(Pivot.UpperLeft); moveDown.setPosition(x + 564, 42, false); moveDown.setSize(88, 28, false); moveDown.setBorderEdgeRadius(3, false); styleResetButton(moveDown); options.addChild(moveDown);
            AdvancedButton remove = AdvancedButtonFactory.danger(t.get("tc.shop.editor.remove", player), event -> showOfferRemoveConfirmation(offer));
            remove.setPivot(Pivot.UpperLeft); remove.setPosition(x + 286, 72, false); remove.setSize(180, 28, false); remove.setBorderEdgeRadius(3, false); styleResetButton(remove); options.addChild(remove);
        }
    }

    private void moveOffer(ShopOffer offer, int direction) {
        ShopPurchaseResult result = plugin.moveOffer(player, trader, offer, direction);
        if (!result.success) {
            player.showErrorMessageBox(t.get("tc.shop.ui.title", player), result.message);
        } else {
            player.sendTextMessage(c.okay + result.message);
        }
        if (result.success) rebuild();
    }

    private boolean hasEditableOfferFile() {
        return plugin.canEditOfferFile(player, trader);
    }

    private void selectOfferToAdd() {
        player.showItemSelectionMenu(true, true, true, false, item -> {
            if (item != null && item.getName() != null && !item.getName().isBlank()) {
                ShopPurchaseResult result = plugin.addOfferFromCatalog(player, trader, item.getName(), item.getVariant());
                player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
            }
            // Item selection closes a modal client-side. Recreate it instead
            // of rebuilding its stale root. Remove that root server-side too
            // so the fresh modal becomes the sole active input target.
            player.removeUIElement(this);
            if (trader == null) plugin.openShopUI(player);
            else plugin.openTraderUI(player, trader);
        });
    }

    private void showOfferRemoveConfirmation(ShopOffer offer) {
        showSimpleConfirmation(t.get("tc.shop.editor.remove.confirm.title", player),
                t.get("tc.shop.editor.remove.confirm.text", player).replace("PH_OFFER", offerTitle(offer)),
                t.get("tc.shop.editor.remove", player), () -> {
                    ShopPurchaseResult result = plugin.removeOffer(player, trader, offer);
                    player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
                    if (result.success) { selectedSystemOffer = null; rebuild(); }
                }, true);
    }

    private void showSimpleConfirmation(String titleText, String content, String confirmText, Runnable confirm, boolean danger) {
        OZUIElement blocker = new OZUIElement(); blocker.setPivot(Pivot.UpperLeft); blocker.setPosition(0, 0, true); blocker.setSize(100, 100, true); blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089)); blocker.setClickable(true);
        OZUIElement dialog = new OZUIElement(); dialog.setPivot(Pivot.MiddleCenter); dialog.setPosition(50, 50, true); dialog.setSize(500, 210, false); dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9)); dialog.setBorder(1); dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC)); dialog.setBorderEdgeRadius(6, false);
        UILabel title = label(titleText, 20, Font.DefaultBold); title.setPivot(Pivot.UpperLeft); title.setPosition(18, 16, false); title.setSize(464, 28, false); dialog.addChild(title);
        UILabel text = label(content, 14, Font.Default); text.setPivot(Pivot.UpperLeft); text.setPosition(18, 56, false); text.setSize(464, 88, false); text.setTextWrap(true); dialog.addChild(text);
        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> panel.removeChild(blocker)); cancel.setPivot(Pivot.LowerLeft); cancel.setPosition(18, 192, false); cancel.setSize(150, 30, false); dialog.addChild(cancel);
        UIElement okay = danger ? AdvancedButtonFactory.danger(confirmText, event -> { panel.removeChild(blocker); confirm.run(); }) : AdvancedButtonFactory.ok(confirmText, event -> { panel.removeChild(blocker); confirm.run(); }); okay.setPivot(Pivot.LowerRight); okay.setPosition(482, 192, false); okay.setSize(180, 30, false); dialog.addChild(okay);
        blocker.addChild(dialog); panel.addChild(blocker);
    }

    private void showOfferEditor(ShopOffer offer) {
        OZUIElement blocker = new OZUIElement(); blocker.setPivot(Pivot.UpperLeft); blocker.setPosition(0, 0, true);
        blocker.setSize(100, 100, true); blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089)); blocker.setClickable(true);
        OZUIElement dialog = new OZUIElement(); dialog.setPivot(Pivot.MiddleCenter); dialog.setPosition(50, 50, true);
        dialog.setSize(690, 610, false); dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9)); dialog.setBorder(1);
        dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC)); dialog.setBorderEdgeRadius(6, false);
        UILabel title = label(t.get("tc.shop.editor.edit", player) + ": " + offerTitle(offer), 18, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft); title.setPosition(18, 14, false); title.setSize(650, 26, false); dialog.addChild(title);
        Map<String, UITextField> fields = new LinkedHashMap<>();
        Long initialStock = trader != null && trader.factionId() > 0 ? null : economyStateFor(offer).stock();
        String file = trader == null ? plugin.selectedSystemOfferFile(player) : trader.systemOffersFile();
        var assignment = new SystemOfferEditor(plugin).assignedCurrency(file, offer.getId());
        var currency = new java.util.concurrent.atomic.AtomicReference<>(assignment.orElse(""));
        if (assignment.isPresent()) {
            int x = 352;
            int y = trader != null && trader.factionId() > 0 ? 56 : 428;
            UILabel caption = label(t.get("tc.shop.editor.field.currency", player), 12, Font.Default);
            caption.setPivot(Pivot.UpperLeft);
            caption.setPosition(x, y, false);
            caption.setSize(300, 18, false);
            dialog.addChild(caption);
            AdvancedButton picker = AdvancedButtonFactory.defaultButton(currencyLabel(currency.get()), null);
            picker.setClickAction(event -> {
                boolean opened = walletBridge.selectCurrency(player, currency.get(), true, choice -> {
                    currency.set(choice);
                    picker.setText(currencyLabel(choice));
                }, () -> {});
                if (!opened) player.sendTextMessage(c.error + t.get("tc.shop.currency.failed", player));
            });
            picker.setPivot(Pivot.UpperLeft);
            picker.setPosition(x, y + 20, false);
            picker.setSize(300, 28, false);
            dialog.addChild(picker);
        }
        String[] keys = trader != null && trader.factionId() > 0
                ? new String[] { "stockLimit", "basePrice", "minPriceMultiplier", "maxPriceMultiplier", "spreadPercent",
                        "perPlayerDailySellLimit", "globalDailySellLimit" }
                : new String[] { "stock", "targetStock", "stockLimit", "stockMode", "drainPercent", "drainMax", "restockMax", "basePrice", "minPriceMultiplier", "maxPriceMultiplier", "spreadPercent", "perPlayerDailySellLimit", "globalDailySellLimit" };
        for (int index = 0; index < keys.length; index++) {
            String key = keys[index]; int column = index / 7; int row = index % 7; int x = 18 + column * 334; int y = 56 + row * 62;
            UILabel caption = label(t.get("tc.shop.editor.field." + key.toLowerCase(Locale.ROOT), player), 12, Font.Default); caption.setPivot(Pivot.UpperLeft); caption.setPosition(x, y, false); caption.setSize(300, 18, false); dialog.addChild(caption);
            if ("stockMode".equals(key)) continue;
            String initial = "stock".equals(key) ? String.valueOf(initialStock) : editorValue(offer, key);
            UITextField field = textField(initial); field.setPivot(Pivot.UpperLeft); field.setPosition(x, y + 20, false); field.setSize(300, 28, false); field.setMaxCharacters(40); dialog.addChild(field); fields.put(key, field);
        }
        Dropdown modeDropdown = null;
        if (trader == null || trader.factionId() == 0) {
            UILabel modeCaption = label(t.get("tc.shop.editor.field.stockmode", player), 12, Font.Default); modeCaption.setPivot(Pivot.UpperLeft); modeCaption.setPosition(18, 242, false); modeCaption.setSize(300, 18, false); dialog.addChild(modeCaption);
            modeDropdown = new Dropdown(Arrays.stream(ShopStockMode.values()).map(mode -> new DropdownOption(mode.name(), stockModeLabel(mode))).toList(), offer.getStockMode().name(), null);
            modeDropdown.setPivot(Pivot.UpperLeft); modeDropdown.setPosition(18, 262, false); modeDropdown.setSize(300, 28, false); dialog.addChild(modeDropdown);
        }
        UILabel readonly = label(t.get("tc.shop.editor.readonly", player).replace("PH_ID", offer.getId()).replace("PH_ITEM", offer.getItemName()).replace("PH_VARIANT", String.valueOf(offer.getItemVariant())), 11, Font.Default);
        readonly.setPivot(Pivot.UpperLeft); readonly.setPosition(18, 500, false); readonly.setSize(650, 28, false); readonly.setTextWrap(true); dialog.addChild(readonly);
        UILabel context = label(editorContext(), 11, Font.Default); context.setPivot(Pivot.UpperLeft); context.setPosition(18, 536, false); context.setSize(650, 24, false); context.setTextWrap(true); context.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF)); dialog.addChild(context);
        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> panel.removeChild(blocker)); cancel.setPivot(Pivot.LowerLeft); cancel.setPosition(18, 590, false); cancel.setSize(150, 30, false); dialog.addChild(cancel);
        Dropdown selectedMode = modeDropdown;
        UIElement save = AdvancedButtonFactory.ok(t.get("tc.shop.ui.save", player), event -> collectEditorFields(fields, new LinkedHashMap<>(), keys, 0, values -> {
            if (selectedMode != null) values.put("stockMode", selectedMode.getSelectedKey());
            if (initialStock != null && initialStock.equals(values.get("stock"))) values.remove("stock");
            if (assignment.isPresent() && !assignment.get().equals(currency.get())) {
                if (!currency.get().isBlank() && walletBridge.resolveCurrency(currency.get()) == null) {
                    player.sendTextMessage(c.error + t.get("tc.shop.currency.failed", player));
                    return;
                }
                values.put("currency", currency.get());
            }
            panel.removeChild(blocker); ShopPurchaseResult result = plugin.updateOffer(player, trader, offer, values);
            player.sendTextMessage((result.success ? c.okay : c.error) + result.message); if (result.success) rebuild();
        })); save.setPivot(Pivot.LowerRight); save.setPosition(672, 590, false); save.setSize(160, 30, false); dialog.addChild(save);
        blocker.addChild(dialog); panel.addChild(blocker);
    }

    private String currencyLabel(String code) {
        return code.isBlank() ? t.get("tc.shop.editor.currency.inherit", player) : code;
    }

    private void collectEditorFields(Map<String, UITextField> fields, Map<String, Object> values, String[] keys, int index, Consumer<Map<String, Object>> done) {
        if (index >= keys.length) { done.accept(values); return; }
        String key = keys[index];
        if ("stockMode".equals(key)) { collectEditorFields(fields, values, keys, index + 1, done); return; }
        fields.get(key).getCurrentText(player, value -> {
            try { values.put(key, editorValue(key, value)); collectEditorFields(fields, values, keys, index + 1, done); }
            catch (IllegalArgumentException ex) { player.sendTextMessage(c.error + t.get("tc.shop.editor.invalid.value", player)); }
        });
    }

    private Object editorValue(String key, String value) {
        if ("stockMode".equals(key)) return ShopStockMode.valueOf(value.trim().toUpperCase(Locale.ROOT).replace('-', '_')).name();
        if (key.endsWith("Percent") || key.endsWith("Multiplier") || "basePrice".equals(key)) {
            double parsed = Double.parseDouble(value.trim()); if (!Double.isFinite(parsed) || parsed < 0.0d) throw new IllegalArgumentException(); return parsed;
        }
        long parsed = Long.parseLong(value.trim()); if (parsed < 0L) throw new IllegalArgumentException(); return parsed;
    }

    private String editorContext() {
        if (trader != null) return t.get("tc.shop.editor.context.trader", player).replace("PH_TRADER", trader.name()).replace("PH_ID", String.valueOf(trader.npcId())).replace("PH_FILE", trader.systemOffersFile());
        ShopZone zone = plugin.currentShopZone(player).orElse(null);
        return zone == null ? t.get("tc.shop.editor.context.global", player).replace("PH_FILE", plugin.selectedSystemOfferFile(player))
                : t.get("tc.shop.editor.context.zone", player).replace("PH_AREA", zone.getAreaName()).replace("PH_ID", String.valueOf(zone.getAreaId())).replace("PH_FILE", plugin.selectedSystemOfferFile(player));
    }

    private String editorValue(ShopOffer offer, String key) {
        return switch (key) {
            case "stock" -> String.valueOf(economyStateFor(offer).stock()); case "targetStock" -> String.valueOf(offer.getDefaultTargetStock());
            case "stockLimit" -> String.valueOf(offer.getDefaultStockLimit()); case "stockMode" -> offer.getStockMode().name();
            case "drainPercent" -> String.valueOf(offer.getDrainPercent()); case "drainMax" -> String.valueOf(offer.getDrainMax());
            case "restockMax" -> String.valueOf(offer.getRestockMax());
            case "basePrice" -> String.valueOf(offer.getBasePrice()); case "minPriceMultiplier" -> String.valueOf(offer.getMinPriceMultiplier());
            case "maxPriceMultiplier" -> String.valueOf(offer.getMaxPriceMultiplier()); case "spreadPercent" -> String.valueOf(offer.getSpreadPercent());
            case "perPlayerDailySellLimit" -> String.valueOf(offer.getPerPlayerDailySellLimit()); default -> String.valueOf(offer.getGlobalDailySellLimit()); };
    }

    private void addAdminEconomyLine(OZUIElement options, int x, int y, String text) {
        UILabel label = label(text, 11, Font.Default);
        label.setPivot(Pivot.UpperLeft);
        label.setPosition(x, y, false);
        label.setSize(280, 16, false);
        label.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF));
        options.addChild(label);
    }

    private void showResetStockConfirmation(ShopOffer offer, ShopEconomyStore.EconomyState state) {
        OZUIElement blocker = new OZUIElement();
        blocker.setPivot(Pivot.UpperLeft);
        blocker.setPosition(0, 0, true);
        blocker.setSize(100, 100, true);
        blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089));
        blocker.setClickable(true);

        OZUIElement dialog = new OZUIElement();
        dialog.setPivot(Pivot.MiddleCenter);
        dialog.setPosition(50, 50, true);
        dialog.setSize(440, 210, false);
        dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9));
        dialog.setBorder(1);
        dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC));
        dialog.setBorderEdgeRadius(6, false);

        UILabel title = label(t.get("tc.shop.ui.admin.reset.confirm.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 16, false);
        title.setSize(400, 28, false);
        dialog.addChild(title);

        UILabel text = label(t.get("tc.shop.ui.admin.reset.confirm.text", player)
                .replace("PH_OFFER", offerTitle(offer))
                .replace("PH_STOCK", String.valueOf(state.stock()))
                .replace("PH_TARGET", String.valueOf(state.targetStock())), 14, Font.Default);
        text.setPivot(Pivot.UpperLeft);
        text.setPosition(18, 56, false);
        text.setSize(400, 72, false);
        text.setTextWrap(true);
        text.setTextAlign(TextAnchor.UpperLeft);
        dialog.addChild(text);

        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> panel.removeChild(blocker));
        cancel.setPivot(Pivot.LowerLeft);
        cancel.setPosition(18, 192, false);
        cancel.setSize(150, 30, false);
        dialog.addChild(cancel);

        UIElement confirm = AdvancedButtonFactory.ok(t.get("tc.shop.ui.admin.reset.target", player), event -> {
            panel.removeChild(blocker);
            ShopPurchaseResult result = plugin.resetSystemOfferStockToTarget(player, offer);
            player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
            if (result.success) rebuild(); else refreshSystemOptions();
        });
        confirm.setPivot(Pivot.LowerRight);
        confirm.setPosition(422, 192, false);
        confirm.setSize(190, 30, false);
        dialog.addChild(confirm);

        blocker.addChild(dialog);
        panel.addChild(blocker);
    }

    private boolean visibleForAction(ShopOffer offer, OfferAction action) {
        return action == OfferAction.SELL ? offer.isSystemOffer() && offer.canPlayerSellToSystem() : offer.isEnabled();
    }

    private TableRow offerRow(ShopOffer offer, OfferAction action) {
        return new TableRow(Arrays.asList(
                labelCell(offerTitle(offer), 42f),
                labelCell(offerPrice(offer, action), 18f),
                labelCell(offerSource(offer), 22f),
                new TableCell(actionButton(offer, action), 18f)));
    }

    private OZUIElement offerCard(ShopOffer offer, OfferAction action) {
        OZUIElement card = new OZUIElement();
        card.setPivot(Pivot.UpperLeft);
        card.style.width.set(260, Unit.Pixel);
        card.style.height.set(158, Unit.Pixel);
        card.style.marginLeft.set(6);
        card.style.marginRight.set(6);
        card.style.marginTop.set(6);
        card.style.marginBottom.set(10);
        card.setPadding(12);
        card.setBackgroundColor(ShopTheme.color("shop.cardBackground", 0x191614EA));
        card.setBorder(1);
        card.setBorderColor(ShopTheme.color("shop.cardBorder", 0xF2BF3F6B));
        card.setBorderEdgeRadius(6, false);

        OZUIElement icon = offerIcon(offer);
        card.addChild(icon);

        UILabel title = label(offerTitle(offer), 15, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(58, 12, false);
        title.setSize(185, 36, false);
        title.setTextWrap(true);
        title.setTextAlign(TextAnchor.UpperLeft);
        card.addChild(title);

        UILabel source = label(offerSource(offer), 12, Font.Default);
        source.setPivot(Pivot.UpperLeft);
        source.setPosition(58, 50, false);
        source.setSize(185, 22, false);
        source.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF));
        card.addChild(source);

        UILabel description = label(offer.getDescription(player), 12, Font.Default);
        description.setPivot(Pivot.UpperLeft);
        description.setPosition(12, 76, false);
        description.setSize(232, 34, false);
        description.setFontColor(ShopTheme.color("shop.textDescription", 0xD8D0C0FF));
        description.setTextWrap(true);
        description.setTextAlign(TextAnchor.UpperLeft);
        card.addChild(description);

        UILabel price = label(offerPrice(offer, action), 14, Font.DefaultBold);
        price.setPivot(Pivot.LowerLeft);
        price.setPosition(12, 148, false);
        price.setSize(128, 26, false);
        price.setFontColor(ShopTheme.color("shop.textAccent", 0xF2C766FF));
        card.addChild(price);

        UIElement buy = actionButton(offer, action);
        buy.setPivot(Pivot.LowerRight);
        buy.setPosition(246, 148, false);
        buy.setSize(88, 26, false);
        card.addChild(buy);

        return card;
    }

    private OZUIElement offerIcon(ShopOffer offer) {
        TextureAsset asset = ShopOfferIcons.resolve(player, offer);

        OZUIElement icon = new OZUIElement();
        icon.setPivot(Pivot.UpperLeft);
        icon.setPosition(12, 12, false);
        icon.setSize(36, 36, false);
        icon.setBackgroundColor(0, 0, 0, 0);
        if (asset != null) {
            icon.style.backgroundImage.set(asset);
            icon.style.backgroundImageScaleMode.set(ScaleMode.ScaleToFit);
        }
        return icon;
    }

    private String offerTitle(ShopOffer offer) {
        if (offer.getItemName().isBlank()) {
            return offer.getTitle(player);
        }
        return ShopItemNames.label(offer.getItemName(), offer.getItemVariant(), offer.getTitle(player),
                player.getLanguage());
    }

    private String offerPrice(ShopOffer offer, OfferAction action) {
        ShopOffer pricedOffer = offer.isSystemOffer()
                ? (trader == null ? plugin.dynamicEconomyOffer(player, offer, 1) : plugin.dynamicTraderOffer(trader, offer, 1))
                : offer;
        String currency = currencyIdentifier(offer);
        if (action == OfferAction.SELL) {
            if (offer.isSystemOffer()) {
                ShopService.SellQuote quote = sellQuote(offer, 1);
                return (quote.sellable() ? quote.payout() : 0L) + " " + currency;
            }
            return pricedOffer.getBuyPrice() + " " + currency;
        }
        try {
            return pricedOffer.getPrice(player) + " " + currency;
        } catch (RuntimeException ex) {
            return t.get("tc.shop.ui.price.error", player);
        }
    }

    private String cardPrice(ShopOffer pricedOffer, OfferAction action) {
        boolean supported = action == OfferAction.BUY ? pricedOffer.canPlayerBuyFromSystem()
                : pricedOffer.canPlayerSellToSystem();
        if (!supported) return t.get("tc.shop.ui.trading.price.unavailable", player);
        return action.packagePrice(pricedOffer) + " " + currencyIdentifier(pricedOffer);
    }

    private String currencyIdentifier(ShopOffer offer) {
        if (offer == null || offer.getCurrencyIdentifier().isBlank()) {
            return t.get("tc.shop.currency.failed", player);
        }
        return offer.getCurrencyIdentifier();
    }

    private String offerSource(ShopOffer offer) {
        return offer.getSource().isBlank() ? offer.getPluginIdentifier() : offer.getSource();
    }

    private ShopPurchaseResult buyOffer(ShopOffer offer, int quantity) {
        if (!plugin.currentOfferCurrency(player, trader, offer)) return currencyFailure();
        if (trader == null) return plugin.purchase(player, offer.getId(), quantity);
        return offer.isSystemOffer() ? plugin.traderPurchase(player, trader, offer.getId(), quantity)
                : plugin.purchasePluginOfferAtTrader(player, trader, offer.getId(), quantity);
    }

    private ShopPurchaseResult currencyFailure() {
        return ShopPurchaseResult.failure(ShopErrorCode.PAYMENT_FAILED, t.get("tc.shop.currency.failed", player));
    }

    private ShopPurchaseResult sellOffer(ShopOffer offer, int quantity) {
        if (!plugin.currentOfferCurrency(player, trader, offer)) return currencyFailure();
        return trader == null ? plugin.sell(player, offer.getId(), quantity)
                : plugin.traderSell(player, trader, offer.getId(), quantity);
    }

    private ShopPurchaseResult sellOffer(ShopOffer offer, int quantity, ShopService.SellQuote quote) {
        if (!plugin.currentOfferCurrency(player, trader, offer)) return currencyFailure();
        return trader == null ? plugin.sell(player, offer.getId(), quantity, quote)
                : plugin.traderSell(player, trader, offer.getId(), quantity, quote);
    }

    private UIElement actionButton(ShopOffer offer, OfferAction action) {
        AdvancedButton button = AdvancedButtonFactory
                .defaultButton(t.get(action == OfferAction.SELL ? "tc.shop.ui.sell" : "tc.shop.ui.buy", player), event -> {
                    if (action == OfferAction.BUY && !offer.isSystemOffer()
                            && ShopPlayerPreferences.pluginPurchaseConfirmationEnabled(player)) {
                        showPluginPurchaseConfirmation(offer);
                        return;
                    }
                    completePluginOfferAction(offer, action);
                });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(4, 5, false);
        button.setSize(82, 22, false);
        button.setBorderEdgeRadius(3, false);
        return button;
    }

    private void completePluginOfferAction(ShopOffer offer, OfferAction action) {
        ShopPurchaseResult result = action == OfferAction.SELL
                ? sellOffer(offer, 1)
                : buyOffer(offer, 1);
        if (!result.success) {
            player.showErrorMessageBox(t.get("tc.shop.ui.title", player), plugin.purchaseMessage(player, result));
        } else {
            player.sendTextMessage(c.okay + result.message);
        }
        if (result.success && action == OfferAction.BUY && !offer.isSystemOffer()
                && ShopPlayerPreferences.pluginPurchaseSuccessMessageEnabled(player)) {
            player.showSuccessMessageBox(t.get("tc.shop.ui.title", player), result.message);
        }
        if (!result.success) rebuild();
    }

    private void showPluginPurchaseConfirmation(ShopOffer offer) {
        String text = t.get("tc.shop.ui.plugin.purchase.confirm.text", player)
                .replace("PH_OFFER", offerTitle(offer))
                .replace("PH_PRICE", offerPrice(offer, OfferAction.BUY));
        player.showMessageBox(net.risingworld.api.ui.MessageBoxButtons.Yes_No,
                t.get("tc.shop.ui.plugin.purchase.confirm.title", player), text, 0,
                answer -> { if (answer == 0) completePluginOfferAction(offer, OfferAction.BUY); });
    }

    private void executeSystemAction(ShopOffer offer, UITextField amountField, boolean sellToSystem) {
        amountField.getCurrentText(player, amountText -> {
            int amount = parseStrictPositiveInt(amountText);
            int quantity = quantityForAmount(offer, amountText);
            if (amount <= 0 || quantity <= 0) {
                refreshSystemOptions();
                return;
            }
            if (!sellToSystem && !canBuySelectedSystemAmount(offer, amountText)) {
                refreshSystemOptions();
                return;
            }
            if (sellToSystem && requiredSystemSellAmount(offer, amountText) > inventoryAmount(offer)) {
                player.sendTextMessage(c.warning + t.get("tc.shop.ui.not.in.inventory", player));
                refreshSystemOptions();
                return;
            }
            if (sellToSystem) {
                ShopService.SellQuote quote = sellQuote(offer, quantity);
                if (quote.requiresConditionConfirmation()) {
                    showConditionSellConfirmation(offer, quantity, quote);
                    return;
                }
            }
            completeSystemAction(offer, quantity, sellToSystem);
        });
    }

    private void completeSystemAction(ShopOffer offer, int quantity, boolean sellToSystem) {
        ShopPurchaseResult result = sellToSystem
                ? sellOffer(offer, quantity)
                : buyOffer(offer, quantity);
        player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
        if (result.success) systemAmountDraft = null;
        else refreshSystemOfferList();
    }

    private void completeSystemAction(ShopOffer offer, int quantity, boolean sellToSystem, ShopService.SellQuote quote) {
        if (!sellToSystem || !quote.sellable()) {
            refreshSystemOfferList();
            return;
        }
        ShopPurchaseResult result = sellOffer(offer, quantity, quote);
        player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
        if (result.success) systemAmountDraft = null;
        else refreshSystemOfferList();
    }

    private void showConditionSellConfirmation(ShopOffer offer, int quantity, ShopService.SellQuote quote) {
        java.util.Set<Integer> selected = quote.initiallySelectedCandidateIndexes();
        showConditionSellConfirmation(offer, quantity, quote, selected);
    }

    private void showConditionSellConfirmation(ShopOffer offer, int quantity, ShopService.SellQuote quote,
            java.util.Set<Integer> selected) {
        OZUIElement blocker = new OZUIElement();
        blocker.setPivot(Pivot.UpperLeft);
        blocker.setPosition(0, 0, true);
        blocker.setSize(100, 100, true);
        blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089));
        blocker.setClickable(true);

        OZUIElement dialog = new OZUIElement();
        dialog.setPivot(Pivot.MiddleCenter);
        dialog.setPosition(50, 50, true);
        dialog.setSize(760, 440, false);
        dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9));
        dialog.setBorder(1);
        dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC));
        dialog.setBorderEdgeRadius(6, false);

        UILabel title = label(t.get("tc.shop.ui.sell.condition.confirm.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 16, false);
        title.setSize(724, 28, false);
        dialog.addChild(title);

        UILabel intro = label(t.get("tc.shop.ui.sell.condition.confirm.text", player)
                .replace("PH_OFFER", offerTitle(offer)), 13, Font.Default);
        intro.setPivot(Pivot.UpperLeft);
        intro.setPosition(18, 52, false);
        intro.setSize(724, 32, false);
        intro.setTextWrap(true);
        dialog.addChild(intro);

        UIScrollView breakdownScroll = new UIScrollView(ScrollViewMode.Vertical);
        breakdownScroll.setPivot(Pivot.UpperLeft);
        breakdownScroll.setPosition(18, 92, false);
        breakdownScroll.setSize(724, 250, false);
        dialog.addChild(breakdownScroll);

        int lineIndex = 0;
        for (ShopService.SellQuoteLine line : quote.candidateLines()) {
            final int index = lineIndex++;
            if (line.maxDurability() <= 0 && "Normal".equals(line.modifier())) {
                UILabel standard = label(sellConditionLine(line, currencyIdentifier(offer)), 12, Font.Default);
                standard.setPivot(Pivot.UpperLeft);
                standard.setPosition(0, index * 38, false);
                standard.setSize(700, 34, false);
                breakdownScroll.addChild(standard);
                continue;
            }
            AdvancedButton choice = AdvancedButtonFactory.defaultButton(
                    (selected.contains(index) ? "[x] " : "[ ] ") + sellConditionLine(line, currencyIdentifier(offer)), event -> {
                        java.util.Set<Integer> changed = new java.util.HashSet<>(selected);
                        if (!changed.add(index)) changed.remove(index);
                        panel.removeChild(blocker);
                        showConditionSellConfirmation(offer, quantity, quote, changed);
                    });
            choice.setPivot(Pivot.UpperLeft);
            choice.setPosition(0, index * 38, false);
            choice.setSize(700, 34, false);
            breakdownScroll.addChild(choice);
        }

        UILabel total = label(t.get("tc.shop.ui.sell.condition.total", player)
                .replace("PH_PAYOUT", quote.selectLines(selected).payout() + " " + currencyIdentifier(offer)), 15, Font.DefaultBold);
        total.setPivot(Pivot.UpperLeft);
        total.setPosition(18, 350, false);
        total.setSize(500, 28, false);
        total.setFontColor(ShopTheme.color("shop.textAccent", 0xF2C766FF));
        dialog.addChild(total);

        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> panel.removeChild(blocker));
        cancel.setPivot(Pivot.LowerLeft);
        cancel.setPosition(18, 422, false);
        cancel.setSize(170, 30, false);
        dialog.addChild(cancel);

        AdvancedButton confirm = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.sell.confirm", player), event -> {
            panel.removeChild(blocker);
            completeSystemAction(offer, quantity, true, quote.selectLines(selected));
        });
        confirm.setPivot(Pivot.LowerRight);
        confirm.setPosition(742, 422, false);
        confirm.setSize(190, 30, false);
        confirm.setBorderEdgeRadius(3, false);
        styleConditionSellButton(confirm);
        dialog.addChild(confirm);

        blocker.addChild(dialog);
        panel.addChild(blocker);
    }

    private String sellConditionBreakdown(ShopService.SellQuote quote, String currency) {
        StringBuilder lines = new StringBuilder();
        for (ShopService.SellQuoteLine line : quote.lines()) {
            if (lines.length() > 0) {
                lines.append('\n');
            }
            int durabilityPercent = line.maxDurability() <= 0 ? 100
                    : (int) Math.round(100.0d * line.durability() / line.maxDurability());
            int modifierPercent = (int) Math.round(100.0d * line.modifierMultiplier());
            lines.append(t.get("tc.shop.ui.sell.condition.line", player)
                    .replace("PH_AMOUNT", String.valueOf(line.amount()))
                    .replace("PH_DURABILITY_PERCENT", String.valueOf(durabilityPercent))
                    .replace("PH_DURABILITY", String.valueOf(line.durability()))
                    .replace("PH_MAX_DURABILITY", String.valueOf(line.maxDurability()))
                    .replace("PH_MODIFIER_PERCENT", String.valueOf(modifierPercent))
                    .replace("PH_MODIFIER", localizedModifier(line.modifier()))
                    .replace("PH_BASE", line.basePayout() + " " + currency)
                    .replace("PH_PAYOUT", line.payout() + " " + currency));
        }
        return lines.toString();
    }

    private String sellConditionLine(ShopService.SellQuoteLine line, String currency) {
        int durabilityPercent = line.maxDurability() <= 0 ? 100
                : (int) Math.round(100.0d * line.durability() / line.maxDurability());
        return t.get("tc.shop.ui.sell.condition.line", player)
                .replace("PH_AMOUNT", String.valueOf(line.amount()))
                .replace("PH_DURABILITY_PERCENT", String.valueOf(durabilityPercent))
                .replace("PH_DURABILITY", String.valueOf(line.durability()))
                .replace("PH_MAX_DURABILITY", String.valueOf(line.maxDurability()))
                .replace("PH_MODIFIER_PERCENT", String.valueOf((int) Math.round(100.0d * line.modifierMultiplier())))
                .replace("PH_MODIFIER", localizedModifier(line.modifier())).replace("PH_BASE", line.basePayout() + " " + currency)
                .replace("PH_PAYOUT", line.payout() + " " + currency);
    }

    private String localizedModifier(String name) {
        if (name == null || name.isBlank()) return "";
        if ("Normal".equals(name)) return name;
        String localized = net.risingworld.api.Server.getLocalizedString(player.getLanguage(),
                "item.modifier." + name.toLowerCase(java.util.Locale.ROOT));
        return localized == null || localized.isBlank() ? name : localized;
    }

    public void onAmountFieldChanged(UITextField field, String newText) {
        if (field == null || field != selectedSystemAmountField || selectedSystemEffectiveOffer == null) {
            if (field != null && field == zoneNameField) {
                zoneNameDraft = newText == null ? "" : newText.trim();
            }
            if (field != null && field == zoneOfferFileField) {
                zoneOfferFileDraft = newText == null ? "" : newText.trim();
            }
            return;
        }
        systemAmountDraft = newText;
        if (selectedSystemBuyPreviewLabel != null) {
            selectedSystemBuyPreviewLabel.setText(systemBuyPreviewText(selectedSystemEffectiveOffer, newText));
        }
        if (selectedSystemSellPreviewLabel != null) {
            selectedSystemSellPreviewLabel.setText(systemSellPreviewText(selectedSystemEffectiveOffer, newText));
        }
        if (selectedSystemStatusLabel != null) {
            int quantity = quantityForAmount(selectedSystemEffectiveOffer, newText);
            selectedSystemStatusLabel.setText(economyDisabledLabel(
                    buyDisabledReason(selectedSystemEffectiveOffer, quantity),
                    sellDisabledReason(selectedSystemEffectiveOffer, quantity)));
        }
        updateSelectedSystemBuyButton(newText);
        updateSelectedSystemSellButton(newText);
    }

    private List<Item> inventoryItems() {
        Inventory inventory = player.getInventory();
        List<Item> items = new ArrayList<>();
        for (SlotType slotType : SlotType.values()) {
            int slots = inventory.getSlotCount(slotType);
            for (int slot = 0; slot < slots; slot++) {
                Item item = inventory.getItem(slot, slotType);
                if (item != null && item.isValid() && item.getStack() > 0) items.add(item);
            }
        }
        return items;
    }

    private static boolean matchesInventoryItem(Item item, ShopOffer offer) {
        return ShopItemNames.matches(item, offer.getItemName(), offer.getItemVariant(), offer.getItemTypeId());
    }

    private int inventoryAmount(ShopOffer offer) {
        return inventoryItems().stream().filter(item -> matchesInventoryItem(item, offer)).mapToInt(Item::getStack).sum();
    }

    private String stockLabel(ShopOffer offer, ShopEconomyStore.EconomyState state) {
        if (offer != null && offer.getStockMode() == ShopStockMode.STATIC) {
            return t.get("tc.shop.ui.stock.unlimited", player);
        }
        if (state == null || !state.limited()) {
            return t.get("tc.shop.ui.stock.unlimited", player);
        }
        return state.stock() + " / " + state.stockLimit();
    }

    private String adminNextTickLabel(ShopEconomyStore.EconomyTickStatus status) {
        if (status == null || !status.active()) {
            return t.get("tc.shop.ui.admin.next.tick", player)
                    .replace("PH_DRAIN", t.get("tc.shop.ui.tick.inactive", player))
                    .replace("PH_RESTOCK", t.get("tc.shop.ui.tick.inactive", player));
        }
        return t.get("tc.shop.ui.admin.next.tick", player)
                .replace("PH_DRAIN", tickLabel(status.nextDrainAt()))
                .replace("PH_RESTOCK", tickLabel(status.nextRestockAt()));
    }

    private String tickLabel(long timestamp) {
        if (timestamp <= 0L) {
            return t.get("tc.shop.ui.tick.inactive", player);
        }
        long remainingMillis = timestamp - System.currentTimeMillis();
        if (remainingMillis <= 0L) {
            return t.get("tc.shop.ui.tick.now", player);
        }
        return t.get("tc.shop.ui.tick.in", player)
                .replace("PH_TIME", durationLabel(remainingMillis));
    }

    private static String durationLabel(long millis) {
        long totalSeconds = Math.max(1L, (long) Math.ceil(millis / 1000.0d));
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
        }
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private String systemSellPreviewText(ShopOffer offer, String amountText) {
        if (offer == null || !offer.canPlayerSellToSystem()) {
            return "";
        }
        int quantity = quantityForAmount(offer, amountText);
        ShopService.SellQuote quote = sellQuote(offer, quantity);
        String currency = currencyIdentifier(offer);
        return t.get("tc.shop.ui.sell.preview", player)
                .replace("PH_PRICE", quantity <= 0 || !quote.sellable()
                        ? "0 " + currency
                        : quote.payout() + " " + currency);
    }

    private String systemBuyPreviewText(ShopOffer offer, String amountText) {
        if (offer == null || !offer.canPlayerBuyFromSystem()) {
            return "";
        }
        int quantity = quantityForAmount(offer, amountText);
        ShopOffer pricedOffer = trader == null
                ? plugin.dynamicEconomyOffer(player, offer, quantity)
                : plugin.dynamicTraderOffer(trader, offer, quantity);
        String currency = currencyIdentifier(offer);
        try {
            return t.get("tc.shop.ui.buy.preview", player)
                    .replace("PH_PRICE", quantity <= 0
                            ? "0 " + currency
                            : pricedOffer.getPrice(player) + " " + currency);
        } catch (RuntimeException ex) {
            return t.get("tc.shop.ui.price.error", player);
        }
    }

    private void updateSelectedSystemBuyButton(String amountText) {
        if (selectedSystemBuyButton == null || selectedSystemEffectiveOffer == null) {
            return;
        }
        boolean enabled = canBuySelectedSystemAmount(selectedSystemEffectiveOffer, amountText);
        selectedSystemBuyButton.setPivot(Pivot.UpperLeft);
        selectedSystemBuyButton.setPosition(0, 12, false);
        selectedSystemBuyButton.setSize(116, 30, false);
        selectedSystemBuyButton.setBorder(1);
        selectedSystemBuyButton.setBorderEdgeRadius(3, false);
        if (enabled) {
            styleBuyButton(selectedSystemBuyButton);
            selectedSystemBuyButton.setClickable(true);
        } else {
            styleDisabledButton(selectedSystemBuyButton);
            selectedSystemBuyButton.setClickable(false);
        }
    }

    private void updateSelectedSystemSellButton(String amountText) {
        if (selectedSystemSellButton == null || selectedSystemEffectiveOffer == null) {
            return;
        }
        int quantity = quantityForAmount(selectedSystemEffectiveOffer, amountText);
        boolean enabled = quantity > 0
                && requiredSystemSellAmount(selectedSystemEffectiveOffer, amountText) <= selectedSystemInventoryAmount
                && sellDisabledReason(selectedSystemEffectiveOffer, quantity).isBlank();
        selectedSystemSellButton.setPivot(Pivot.UpperLeft);
        selectedSystemSellButton.setPosition(0, 52, false);
        selectedSystemSellButton.setSize(116, 30, false);
        selectedSystemSellButton.setBorder(1);
        selectedSystemSellButton.setBorderEdgeRadius(3, false);
        if (enabled) {
            ShopService.SellQuote quote = sellQuote(selectedSystemEffectiveOffer, quantity);
            if (quote.requiresConditionConfirmation()) {
                styleConditionSellButton(selectedSystemSellButton);
            } else {
                styleSellButton(selectedSystemSellButton);
            }
            selectedSystemSellButton.setClickable(true);
        } else {
            styleDisabledButton(selectedSystemSellButton);
            selectedSystemSellButton.setClickable(false);
        }
    }

    private void styleBuyButton(AdvancedButton button) {
        button.setBackgroundColor(ShopTheme.color("shop.buttonGold", 0x896011F4));
        button.setBorderColor(ShopTheme.color("shop.buttonBorder", 0xF2BF3F9E));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonGoldHover", 0xA07016F5));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonHoverBorder", 0xF2C766DD));
        button.setHoverBorderWidth(1);
    }

    private void styleSellButton(AdvancedButton button) {
        button.setBackgroundColor(ShopTheme.color("shop.inventoryFilterActive", 0x1E6628F4));
        button.setBorderColor(ShopTheme.color("shop.buttonPositiveBorder", 0x7FE07F93));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonPositiveHover", 0x2B7A35F5));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonPositiveHoverBorder", 0x9FE2A0DD));
        button.setHoverBorderWidth(1);
    }

    private void styleConditionSellButton(AdvancedButton button) {
        button.setBackgroundColor(ShopTheme.color("shop.buttonOrange", 0x894C0FF4));
        button.setBorderColor(ShopTheme.color("shop.buttonGoldBorder", 0xF2BF3FB7));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonOrangeHover", 0xA85B10F5));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonHoverBorder", 0xF2C766DD));
        button.setHoverBorderWidth(1);
    }

    private void styleDisabledButton(AdvancedButton button) {
        button.setBackgroundColor(ShopTheme.color("shop.buttonDisabled", 0x19191972));
        button.setBorderColor(ShopTheme.color("shop.buttonDisabledBorder", 0x72727259));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonDisabledHover", 0x1A1A1A73));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonDisabledHoverBorder", 0x73737359));
        button.setHoverBorderWidth(1);
    }

    private void styleResetButton(AdvancedButton button) {
        button.setBackgroundColor(ShopTheme.color("shop.buttonNegative", 0x752D1EF4));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonNegativeHover", 0x8A3024F5));
        button.setBorderColor(ShopTheme.color("shop.buttonNegativeBorder", 0xF26B5193));
        button.setHoverBorderColor(ShopTheme.color("shop.buttonNegativeHoverBorder", 0xD89272DD));
        button.setHoverBorderWidth(1);
    }

    private int requiredSystemSellAmount(ShopOffer offer, String amountText) {
        int quantity = quantityForAmount(offer, amountText);
        return quantity <= 0 ? 0 : Math.max(1, offer.getAmount()) * quantity;
    }

    private int quantityForAmount(ShopOffer offer, String amountText) {
        int amount = parseStrictPositiveInt(amountText);
        return amount <= 0 ? 0 : Math.max(1, (int) Math.ceil((double) amount / Math.max(1, offer.getAmount())));
    }

    private ShopEconomyStore.EconomyState economyStateFor(ShopOffer offer) {
        return trader == null ? plugin.economyStateFor(player, offer) : plugin.traderEconomyStateFor(trader, offer);
    }

    private String buyDisabledReason(ShopOffer offer, int quantity) {
        return trader == null ? plugin.systemBuyDisabledReason(player, offer, quantity)
                : plugin.traderBuyDisabledReason(player, trader, offer, quantity);
    }

    private String sellDisabledReason(ShopOffer offer, int quantity) {
        return trader == null ? plugin.systemSellDisabledReason(player, offer, quantity)
                : plugin.traderSellDisabledReason(player, trader, offer, quantity);
    }

    private ShopService.SellQuote sellQuote(ShopOffer offer, int quantity) {
        return trader == null ? plugin.sellQuote(player, offer, quantity)
                : plugin.traderSellQuote(player, trader, offer, quantity);
    }

    private boolean canBuySelectedSystemAmount(ShopOffer offer, String amountText) {
        int quantity = quantityForAmount(offer, amountText);
        if (quantity <= 0) {
            return false;
        }
        ShopEconomyStore.EconomyState state = economyStateFor(offer);
        long requiredAmount = (long) Math.max(1, offer.getAmount()) * quantity;
        if (offer.getStockMode() != ShopStockMode.STATIC && state != null && state.limited()
                && state.stock() < requiredAmount) {
            return false;
        }
        String disabledReason = buyDisabledReason(offer, quantity);
        if (disabledReason != null && !disabledReason.isBlank()) {
            return false;
        }
        long price;
        try {
            price = plugin.dynamicEconomyOffer(player, offer, quantity).getPrice(player);
        } catch (RuntimeException ex) {
            return false;
        }
        if (price <= 0L) {
            return true;
        }
        WalletBridge.BalanceInfo balance = walletBridge.balance(player.getDbID(), currencyIdentifier(offer));
        return balance.success() && balance.balance() >= price;
    }

    private String stockModeLabel(ShopStockMode stockMode) {
        ShopStockMode mode = stockMode == null ? ShopStockMode.STATIC : stockMode;
        return t.get("TC_SHOP_UI_STOCK_MODE_" + mode.name(), player);
    }

    private boolean matchesSystemOfferFilter(ShopOffer offer) {
        String filter = systemOfferFilter == null ? "" : systemOfferFilter.trim().toLowerCase(Locale.ROOT);
        if (filter.isBlank()) {
            return true;
        }
        ShopOffer displayOffer = plugin.configuredSystemOffer(player, offer);
        return offerTitle(displayOffer).toLowerCase(Locale.ROOT).contains(filter)
                || displayOffer.getItemName().toLowerCase(Locale.ROOT).contains(filter)
                || displayOffer.getTitle(player).toLowerCase(Locale.ROOT).contains(filter);
    }

    private void applySystemCardStyle(ItemSlot card, boolean selected) {
        card.setBorder(selected ? 2 : 1);
        card.setBorderColor(selected
                ? ShopTheme.color("shop.cardSelectedBorder", 0xF2BF3FE5) : ShopTheme.color("shop.cardBorder", 0xF2BF3F6B));
    }

    private String sellLimitTooltip(ShopOffer offer) {
        String unlimited = t.get("tc.shop.ui.stock.unlimited", player);
        long personal = offer.usesPlayerSellLimits() ? offer.getPerPlayerDailySellLimit() : 0L;
        long global = offer.usesPlayerSellLimits() ? offer.getGlobalDailySellLimit() : 0L;
        return t.get("tc.shop.ui.limit.tooltip", player)
                .replace("PH_PLAYER", personal > 0 ? Long.toString(personal) : unlimited)
                .replace("PH_GLOBAL", global > 0 ? Long.toString(global) : unlimited);
    }

    private String sellLimitLabel(ShopOffer offer) {
        if (offer == null || !offer.usesPlayerSellLimits()) {
            return t.get("tc.shop.ui.limit.none", player);
        }
        long playerLimit = offer.getPerPlayerDailySellLimit();
        long globalLimit = offer.getGlobalDailySellLimit();
        if (playerLimit <= 0L && globalLimit <= 0L) {
            return t.get("tc.shop.ui.limit.none", player);
        }
        String playerPart = playerLimit > 0L
                ? t.get("tc.shop.ui.limit.player", player).replace("PH_LIMIT", String.valueOf(playerLimit))
                : "";
        String globalPart = globalLimit > 0L
                ? t.get("tc.shop.ui.limit.global", player).replace("PH_LIMIT", String.valueOf(globalLimit))
                : "";
        if (playerPart.isBlank()) {
            return globalPart;
        }
        if (globalPart.isBlank()) {
            return playerPart;
        }
        return playerPart + ", " + globalPart;
    }

    private String economyDisabledLabel(String buyDisabled, String sellDisabled) {
        boolean buyBlocked = buyDisabled != null && !buyDisabled.isBlank();
        boolean sellBlocked = sellDisabled != null && !sellDisabled.isBlank();
        if (!buyBlocked && !sellBlocked) {
            return "";
        }
        if (buyBlocked && sellBlocked && buyDisabled.equals(sellDisabled)) {
            return t.get("tc.shop.ui.economy.blocked", player).replace("PH_REASON", buyDisabled);
        }
        if (buyBlocked && sellBlocked) {
            return t.get("tc.shop.ui.economy.blocked.buy.sell", player)
                    .replace("PH_BUY_REASON", buyDisabled)
                    .replace("PH_SELL_REASON", sellDisabled);
        }
        if (buyBlocked) {
            return t.get("tc.shop.ui.economy.blocked.buy", player).replace("PH_REASON", buyDisabled);
        }
        return t.get("tc.shop.ui.economy.blocked.sell", player).replace("PH_REASON", sellDisabled);
    }

    private UITextField textField(String value) {
        UITextField field = new UITextField(value == null ? "" : value);
        field.setReadOnly(false);
        field.setBackgroundColor(ShopTheme.color("shop.inputBackground", 0x050505C6));
        field.setBorder(1);
        field.setBorderColor(ShopTheme.color("shop.inputBorder", 0xF2BF3F75));
        field.setBorderEdgeRadius(4, false);
        field.setFontColor(ShopTheme.color("shop.inputText", 0xFFFFFFFF));
        field.setFontSize(13);
        return field;
    }

    private static int parseStrictPositiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value == null ? "" : value.trim());
        return parsed > 0 ? parsed : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private void setupZoneTab() {
        Area area = player.getCurrentArea();
        if (area == null || area.getID() <= 0L) {
            UILabel empty = label(t.get("tc.shop.zone.no.area", player), 15, Font.Default);
            empty.setPivot(Pivot.UpperLeft);
            empty.setPosition(18, 18, false);
            empty.setSize(90, 40, true);
            empty.setTextWrap(true);
            body.addChild(empty);
            return;
        }
        ShopZone zone = plugin.currentShopZone(player).orElse(null);
        if (zone == null) {
            setupUnmarkedZone(area);
            return;
        }
        setupMarkedZone(area, zone);
    }

    private void setupUnmarkedZone(Area area) {
        UILabel title = label(t.get("tc.shop.ui.zone.current.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 18, false);
        title.setSize(520, 30, false);
        body.addChild(title);

        addZoneLine(18, 64, t.get("tc.shop.ui.zone.area.name", player)
                .replace("PH_AREA", areaName(area)));
        addZoneLine(18, 88, t.get("tc.shop.ui.zone.area.id", player)
                .replace("PH_AREA_ID", String.valueOf(area.getID())));

        AdvancedButton create = AdvancedButtonFactory.defaultButton(t.get("tc.menu.shop.zone.create", player), event -> {
            plugin.createOrEnableCurrentZone(player).ifPresentOrElse(zone -> {
                player.sendTextMessage(c.okay + t.get("tc.shop.zone.created", player)
                        .replace("PH_AREA", zone.getAreaName())
                        .replace("PH_AREA_ID", String.valueOf(zone.getAreaId())));
                activeTab = Tab.ZONE;
                rebuild();
            }, () -> player.sendTextMessage(c.warning + t.get("tc.shop.zone.no.area", player)));
        });
        create.setPivot(Pivot.UpperLeft);
        create.setPosition(18, 130, false);
        create.setSize(220, 32, false);
        body.addChild(create);
    }

    private void setupMarkedZone(Area area, ShopZone zone) {
        UILabel title = label(t.get("tc.shop.ui.zone.config.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 18, false);
        title.setSize(520, 30, false);
        body.addChild(title);

        addZoneLine(18, 54, t.get("tc.shop.ui.zone.area.info", player)
                .replace("PH_AREA", areaName(area))
                .replace("PH_AREA_ID", String.valueOf(area.getID())));

        addZoneLabel(18, 92, t.get("tc.shop.ui.zone.name.label", player));
        zoneNameDraft = zone.getAreaName();
        zoneNameField = textField(zone.getAreaName());
        zoneNameField.setPivot(Pivot.UpperLeft);
        zoneNameField.setPosition(18, 118, false);
        zoneNameField.setSize(320, 30, false);
        zoneNameField.setMaxCharacters(80);
        body.addChild(zoneNameField);
        body.addChild(zoneButton(t.get("tc.shop.ui.save", player), 354, 118, 118,
                event -> zoneNameField.getCurrentText(player, value -> {
                    ShopZone updated = plugin.setZoneName(zone.getAreaId(), value);
                    if (updated == null) {
                        player.sendTextMessage(c.error + t.get("tc.shop.ui.zone.name.update.failed", player));
                    } else {
                        player.sendTextMessage(c.okay + t.get("tc.shop.ui.zone.name.updated", player)
                                .replace("PH_AREA", updated.getAreaName()));
                    }
                    rebuild();
                })));
        body.addChild(zoneButton(t.get("tc.shop.ui.zone.sync.name", player), 486, 118, 150,
                event -> {
                    ShopZone updated = plugin.syncCurrentZoneName(player);
                    if (updated == null) {
                        player.sendTextMessage(c.error + t.get("tc.shop.ui.zone.name.update.failed", player));
                    } else {
                        player.sendTextMessage(c.okay + t.get("tc.shop.ui.zone.name.updated", player)
                                .replace("PH_AREA", updated.getAreaName()));
                    }
                    rebuild();
                }));

        addZoneLabel(18, 172, t.get("tc.shop.ui.zone.offers.file.label", player));
        zoneOfferFileDraft = zone.getSystemOffersFile();
        zoneOfferFileField = textField(zone.getSystemOffersFile());
        zoneOfferFileField.setPivot(Pivot.UpperLeft);
        zoneOfferFileField.setPosition(18, 198, false);
        zoneOfferFileField.setSize(320, 30, false);
        zoneOfferFileField.setMaxCharacters(120);
        body.addChild(zoneOfferFileField);
        body.addChild(zoneButton(t.get("tc.shop.ui.save", player), 354, 198, 118,
                event -> zoneOfferFileField.getCurrentText(player, value -> {
                    updateZoneOfferFile(zone, value);
                })));
        body.addChild(zoneButton(t.get("tc.shop.ui.zone.offers.reset", player), 486, 198, 150,
                event -> {
                    updateZoneOfferFile(zone, "");
                    rebuild();
                }));

        addCurrencyButton(zone, 486, 284);
        addZoneLabel(18, 254, t.get("tc.shop.ui.zone.systemshop.label", player));
        body.addChild(systemShopModeButton(zone, -1, 18, 284));
        body.addChild(systemShopModeButton(zone, 0, 140, 284));
        body.addChild(systemShopModeButton(zone, 1, 262, 284));

        addZoneLabel(18, 326, t.get("tc.shop.ui.zone.pluginshop.label", player));
        body.addChild(pluginShopModeButton(zone, -1, 18, 354));
        body.addChild(pluginShopModeButton(zone, 0, 140, 354));
        body.addChild(pluginShopModeButton(zone, 1, 262, 354));

        body.addChild(zoneButton(t.get("tc.shop.ui.zone.reset.stocks", player), 18, 428, 260,
                event -> {
                    pendingResetZoneStocks = true;
                    rebuild();
                }));
        UIElement remove = zoneButton(t.get("tc.shop.ui.zone.remove", player), 304, 428, 220,
                event -> {
                    pendingRemoveZone = zone;
                    rebuild();
                });
        if (remove instanceof AdvancedButton removeButton) {
            styleResetButton(removeButton);
        }
        body.addChild(remove);
    }

    private void addZoneLabel(int x, int y, String text) {
        UILabel label = label(text, 13, Font.DefaultBold);
        label.setPivot(Pivot.UpperLeft);
        label.setPosition(x, y, false);
        label.setSize(320, 22, false);
        label.setFontColor(ShopTheme.color("shop.textAccent", 0xF2C766FF));
        body.addChild(label);
    }

    private void addZoneLine(int x, int y, String text) {
        UILabel label = label(text, 14, Font.Default);
        label.setPivot(Pivot.UpperLeft);
        label.setPosition(x, y, false);
        label.setSize(560, 22, false);
        label.setFontColor(ShopTheme.color("shop.textMuted", 0xC8C0B2FF));
        body.addChild(label);
    }

    private void addCurrencyButton(ShopZone zone, int x, int y) {
        if (!player.isAdmin()) return;
        Trader target = trader;
        String assignment = target == null ? zone.getCurrency() : target.currency();
        String effective = target == null ? plugin.zoneCurrency(player) : plugin.traderCurrency(target);
        String label = t.get("tc.shop.currency.change", player) + " · " + effective;
        body.addChild(zoneButton(label, x, y, 250, event -> {
            boolean opened = walletBridge.selectCurrency(player, assignment == null ? effective : assignment,
                    true, choice -> {
                        boolean saved;
                        if (target == null) {
                            saved = plugin.setZoneCurrency(player, zone.getAreaId(), choice);
                        } else {
                            Trader updated = plugin.setTraderCurrency(player, target.npcId(), choice);
                            saved = updated != null;
                            if (saved) trader = updated;
                        }
                        if (!saved) player.sendTextMessage(c.error + t.get("tc.shop.currency.failed", player));
                        rebuild();
                    }, () -> {});
            if (!opened) player.sendTextMessage(c.error + t.get("tc.shop.currency.failed", player));
        }));
    }

    private void setupTraderSettings() {
        UILabel title = label(t.get("tc.shop.trader.ui.settings.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 18, false);
        title.setSize(600, 30, false);
        body.addChild(title);
        addZoneLine(18, 56, t.get(trader.factionId() > 0 ? "tc.shop.trader.ui.faction.account"
                : "tc.shop.trader.ui.account", player)
                .replace("PH_BALANCE", traderBalanceLabel(trader)));
        addCurrencyButton(null, 486, 122);
        if (!plugin.canManageTrader(player, trader)) return;
        body.addChild(zoneButton(t.get("tc.shop.trader.ui.position", player), 486, 310, 250,
                event -> openTraderPositioning()));
        addZoneLabel(18, 96, t.get("tc.shop.trader.ui.name", player));
        UITextField nameField = textField(trader.name());
        nameField.setPivot(Pivot.UpperLeft); nameField.setPosition(18, 122, false); nameField.setSize(320, 30, false);
        body.addChild(nameField);
        body.addChild(zoneButton(t.get("tc.shop.ui.save", player), 354, 122, 118, event ->
                nameField.getCurrentText(player, value -> { Trader updated = plugin.renameTrader(player, trader.npcId(), value);
                    if (updated != null) { trader = updated; rebuild(); } })));
        if (trader.factionId() == 0) {
            addZoneLabel(18, 176, t.get("tc.shop.trader.ui.offers.file", player));
            UITextField fileField = textField(trader.systemOffersFile());
            fileField.setPivot(Pivot.UpperLeft); fileField.setPosition(18, 202, false); fileField.setSize(320, 30, false);
            body.addChild(fileField);
            body.addChild(zoneButton(t.get("tc.shop.ui.save", player), 354, 202, 118, event ->
                    fileField.getCurrentText(player, this::saveTraderOfferFile)));
            body.addChild(zoneButton(t.get(trader.pluginShopEnabled() ? "tc.shop.trader.ui.plugin.on" : "tc.shop.trader.ui.plugin.off", player),
                    18, 270, 260, event -> {
                        trader = plugin.setTraderPluginShopEnabled(trader.npcId(), !trader.pluginShopEnabled());
                        if (!trader.pluginShopEnabled() && activeTab == Tab.PLUGIN) activeTab = Tab.SYSTEM;
                        rebuild();
                    }));
            body.addChild(zoneButton(t.get("tc.shop.trader.replenish", player), 294, 270, 178, event -> {
                ShopPurchaseResult result = plugin.replenishTraderStartCapital(player, trader);
                player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
                rebuild();
            }));
        }
        body.addChild(zoneButton(t.get("tc.shop.trader.ui.random_outfit", player), 18, 310, 220,
                event -> { if (plugin.randomTraderClothing(player, trader)) rebuild(); }));
        body.addChild(zoneButton(t.get("tc.shop.trader.ui.copy_clothing", player), 252, 310, 220,
                event -> { if (plugin.copyTraderClothing(player, trader)) rebuild(); }));
        UIElement dissolve = zoneButton(t.get("tc.shop.trader.ui.dissolve", player), 18, 360, 260,
                event -> confirmTraderDissolve(trader));
        if (dissolve instanceof AdvancedButton dissolveButton) styleResetButton(dissolveButton);
        body.addChild(dissolve);
    }

    private void openTraderPositioning() {
        Trader target = trader;
        if (player.getAttribute("oz.shop.ui.overlay") != this || !plugin.canManageTrader(player, target)) return;
        close();
        OZTools.runAfterModalClose(player, () -> {
            if (player.hasAttribute("oz.shop.ui.overlay")) return;
            if (!plugin.positionTrader(player, target)) {
                player.sendTextMessage(c.warning + t.get("tc.shop.trader.ui.positionUnavailable", player));
            }
        });
    }

    private void confirmTraderDissolve(Trader target) {
        if (target == null || !plugin.canManageTrader(player, target)) return;
        boolean faction = target.factionId() > 0;
        String title = t.get(faction ? "tc.shop.trader.ui.dissolve.faction.title"
                : "tc.shop.trader.ui.dissolve.confirm.title", player);
        String text = t.get(faction ? "tc.shop.trader.ui.dissolve.faction.text"
                : "tc.shop.trader.ui.dissolve.confirm.text", player).replace("PH_TRADER", target.name());
        player.removeUIElement(this);
        player.closeAllActiveUIWindows();
        OZTools.runAfterModalClose(player, () -> player.showMessageBox(MessageBoxButtons.Yes_No_Cancel,
                title, text, 0, answer -> plugin.enqueue(() -> {
                    if (!player.isConnected()) return;
                    if (answer != null && (answer == 0 || answer == 1)) {
                        ShopPurchaseResult result = plugin.dissolveTrader(player, target, answer == 0);
                        player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
                        if (result.success) { close(); return; }
                    }
                    rebuild();
                    player.addUIElement(this, UITarget.Modal);
                })));
    }

    private void setupTraderManagement() {
        TableScrollView table = new TableScrollView(Arrays.asList(t.get("tc.shop.trader.ui.col.name", player),
                t.get("tc.shop.trader.ui.col.id", player), t.get("tc.shop.trader.ui.col.balance", player),
                t.get("tc.shop.trader.ui.col.creator", player), t.get("tc.shop.ui.col.action", player)),
                Arrays.asList(28f, 16f, 20f, 22f, 14f));
        table.setScrollBodyHeight(TABLE_BODY_HEIGHT);
        List<Trader> traders = plugin.listTraders();
        if (traders.isEmpty()) table.addRow(textOnlyRow(t.get("tc.shop.trader.ui.empty", player)));
        else for (Trader value : traders) table.addRow(new TableRow(Arrays.asList(labelCell(value.name(), 28f),
                labelCell(String.valueOf(value.npcId()), 16f), labelCell(traderBalanceLabel(value), 20f),
                labelCell(value.createdBy(), 22f), new TableCell(traderTeleportButton(value), 14f))));
        body.addChild(table);
    }

    private UIElement traderTeleportButton(Trader value) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(t.get("tc.shop.trader.ui.teleport", player), event -> {
            net.risingworld.api.objects.Npc npc = World.getNpc(value.npcId());
            if (npc == null || npc.isDead()) player.sendTextMessage(c.warning + t.get("tc.shop.trader.ui.unavailable", player));
            else player.setPosition(npc.getPosition());
        });
        button.setPivot(Pivot.UpperLeft); button.setPosition(4, 5, false); button.setSize(82, 22, false);
        button.setBorderEdgeRadius(3, false);
        return button;
    }

    private UIElement zoneButton(String text, int x, int y, int width, java.util.function.Consumer<Object> action) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(text, event -> action.accept(event));
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(x, y, false);
        button.setSize(width, 30, false);
        button.setBorderEdgeRadius(3, false);
        return button;
    }

    private UIElement systemShopModeButton(ShopZone zone, int mode, int x, int y) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(systemShopModeLabel(mode), event -> {
            ShopZone updated = plugin.setZoneSystemShop(zone.getAreaId(), mode);
            if (updated != null) {
                player.sendTextMessage(c.okay + t.get("tc.shop.ui.systemshop.updated", player)
                        .replace("PH_AREA", updated.getAreaName())
                        .replace("PH_MODE", systemShopLabel(updated)));
            }
            rebuild();
        });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(x, y, false);
        button.setSize(108, 30, false);
        button.setBorder(1);
        button.setBorderEdgeRadius(3, false);
        if (zone.getSystemShop() == mode) {
            button.setBackgroundColor(ShopTheme.color("shop.buttonGold", 0x896011F4));
            button.setBorderColor(ShopTheme.color("shop.buttonGoldBorder", 0xF2BF3FB7));
        }
        return button;
    }

    private UIElement pluginShopModeButton(ShopZone zone, int mode, int x, int y) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(systemShopModeLabel(mode), event -> {
            plugin.setZonePluginShop(zone.getAreaId(), mode);
            rebuild();
        });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(x, y, false);
        button.setSize(108, 30, false);
        button.setBorder(1);
        button.setBorderEdgeRadius(3, false);
        if (zone.getPluginShop() == mode) {
            button.setBackgroundColor(ShopTheme.color("shop.buttonGold", 0x896011F4));
            button.setBorderColor(ShopTheme.color("shop.buttonGoldBorder", 0xF2BF3FB7));
        }
        return button;
    }

    private String systemShopModeLabel(int mode) {
        return switch (mode) {
            case 0 -> t.get("tc.shop.ui.systemshop.disabled", player);
            case 1 -> t.get("tc.shop.ui.systemshop.enabled", player);
            default -> t.get("tc.shop.ui.systemshop.inherit", player);
        };
    }

    private void updateZoneOfferFile(ShopZone zone, String value) {
        String normalized = value == null ? "" : value.trim();
        if (!normalized.isBlank() && !plugin.offerFileExists(normalized)) {
            showSimpleConfirmation(t.get("tc.shop.editor.create.file.title", player),
                    t.get("tc.shop.editor.create.file.text", player).replace("PH_FILE", normalized),
                    t.get("tc.shop.editor.create.file", player), () -> {
                        if (!plugin.createOfferFile(normalized)) player.sendTextMessage(c.error + t.get("tc.shop.editor.create.file.failed", player));
                        else { updateZoneOfferFile(zone, normalized); rebuild(); }
                    }, false);
            return;
        }
        ShopZone updated = plugin.setZoneSystemOffersFile(zone.getAreaId(), normalized);
        if (updated == null) {
            player.sendTextMessage(c.error + t.get("tc.shop.ui.zone.offers.update.failed", player));
            return;
        }
        plugin.reloadShopZones();
        player.sendTextMessage(c.okay + t.get("tc.shop.ui.zone.offers.updated", player)
                .replace("PH_AREA", updated.getAreaName())
                .replace("PH_FILE", updated.getSystemOffersFile().isBlank()
                        ? t.get("tc.shop.ui.zone.offers.default", player)
                        : updated.getSystemOffersFile()));
    }

    private void saveTraderOfferFile(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!normalized.isBlank() && !plugin.offerFileExists(normalized)) {
            showSimpleConfirmation(t.get("tc.shop.editor.create.file.title", player),
                    t.get("tc.shop.editor.create.file.text", player).replace("PH_FILE", normalized),
                    t.get("tc.shop.editor.create.file", player), () -> {
                        if (!plugin.createOfferFile(normalized)) player.sendTextMessage(c.error + t.get("tc.shop.editor.create.file.failed", player));
                        else { trader = plugin.setTraderOffersFile(trader.npcId(), normalized); rebuild(); }
                    }, false);
            return;
        }
        trader = plugin.setTraderOffersFile(trader.npcId(), normalized); rebuild();
    }

    private static String areaName(Area area) {
        return area.getName() == null || area.getName().isBlank() ? "Area #" + area.getID() : area.getName();
    }

    private void setupAdminTable() {
        TableScrollView table = new TableScrollView(
                Arrays.asList(
                        t.get("tc.shop.ui.col.area", player),
                        t.get("tc.shop.ui.col.area.id", player),
                        t.get("tc.shop.ui.col.systemshop", player),
                        t.get("tc.shop.ui.col.pluginshop", player),
                        t.get("tc.shop.ui.col.created.by", player),
                        t.get("tc.shop.ui.col.action", player)),
                Arrays.asList(27f, 12f, 16f, 16f, 16f, 13f));
        table.setScrollBodyHeight(TABLE_BODY_HEIGHT);

        List<ShopZone> zones = plugin.listShopZones();
        if (zones.isEmpty()) {
            table.addRow(textOnlyRow(t.get("tc.shop.ui.empty.areas", player)));
        } else {
            for (ShopZone zone : zones) {
                table.addRow(zoneRow(zone));
            }
        }
        body.addChild(table);
    }

    private TableRow zoneRow(ShopZone zone) {
        return new TableRow(Arrays.asList(
                labelCell(zone.getAreaName(), 27f),
                labelCell(String.valueOf(zone.getAreaId()), 12f),
                new TableCell(systemShopButton(zone), 16f),
                new TableCell(pluginShopButton(zone), 16f),
                labelCell(zone.getCreatedBy(), 16f),
                new TableCell(removeZoneButton(zone), 13f)));
    }

    private UIElement systemShopButton(ShopZone zone) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(systemShopLabel(zone), event -> {
            int next = zone.getSystemShop() == -1 ? 0 : zone.getSystemShop() == 0 ? 1 : -1;
            ShopZone updated = plugin.setZoneSystemShop(zone.getAreaId(), next);
            if (updated != null) {
                player.sendTextMessage(c.okay + t.get("tc.shop.ui.systemshop.updated", player)
                        .replace("PH_AREA", updated.getAreaName())
                        .replace("PH_MODE", systemShopLabel(updated)));
            }
            rebuild();
        });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(4, 5, false);
        button.setSize(92, 22, false);
        button.setBorderEdgeRadius(3, false);
        return button;
    }

    private UIElement pluginShopButton(ShopZone zone) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(systemShopModeLabel(zone.getPluginShop()), event -> {
            int next = zone.getPluginShop() == -1 ? 0 : zone.getPluginShop() == 0 ? 1 : -1;
            plugin.setZonePluginShop(zone.getAreaId(), next);
            rebuild();
        });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(4, 5, false);
        button.setSize(92, 22, false);
        button.setBorderEdgeRadius(3, false);
        return button;
    }

    private String systemShopLabel(ShopZone zone) {
        return switch (zone.getSystemShop()) {
            case 0 -> t.get("tc.shop.ui.systemshop.disabled", player);
            case 1 -> t.get("tc.shop.ui.systemshop.enabled", player);
            default -> t.get("tc.shop.ui.systemshop.inherit", player);
        };
    }

    private UIElement removeZoneButton(ShopZone zone) {
        AdvancedButton button = AdvancedButtonFactory.defaultButton(t.get("tc.shop.ui.remove", player), event -> {
            pendingRemoveZone = zone;
            rebuild();
        });
        button.setPivot(Pivot.UpperLeft);
        button.setPosition(4, 5, false);
        button.setSize(82, 22, false);
        button.setBorderEdgeRadius(3, false);
        button.setBackgroundColor(ShopTheme.color("shop.buttonDelete", 0xC6281EFF));
        button.setHoverBackgroundColor(ShopTheme.color("shop.buttonDeleteHover", 0xDD3228FF));
        return button;
    }

    private void setupRemoveConfirmation() {
        if (pendingRemoveZone == null) {
            return;
        }

        OZUIElement blocker = new OZUIElement();
        blocker.setPivot(Pivot.UpperLeft);
        blocker.setPosition(0, 0, true);
        blocker.setSize(100, 100, true);
        blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089));
        blocker.setClickable(true);

        OZUIElement dialog = new OZUIElement();
        dialog.setPivot(Pivot.MiddleCenter);
        dialog.setPosition(50, 50, true);
        dialog.setSize(420, 190, false);
        dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9));
        dialog.setBorder(1);
        dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC));
        dialog.setBorderEdgeRadius(6, false);

        UILabel title = label(t.get("tc.shop.ui.remove.confirm.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 16, false);
        title.setSize(380, 28, false);
        dialog.addChild(title);

        UILabel text = label(t.get("tc.shop.ui.remove.confirm.text", player)
                .replace("PH_AREA", pendingRemoveZone.getAreaName()), 14, Font.Default);
        text.setPivot(Pivot.UpperLeft);
        text.setPosition(18, 56, false);
        text.setSize(380, 58, false);
        text.setTextWrap(true);
        text.setTextAlign(TextAnchor.UpperLeft);
        dialog.addChild(text);

        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> {
            pendingRemoveZone = null;
            rebuild();
        });
        cancel.setPivot(Pivot.LowerLeft);
        cancel.setPosition(18, 172, false);
        cancel.setSize(150, 30, false);
        dialog.addChild(cancel);

        UIElement remove = AdvancedButtonFactory.danger(t.get("tc.shop.ui.remove", player), event -> {
            if (plugin.shopZoneService().deleteAreaZone(pendingRemoveZone.getAreaId())) {
                plugin.reloadShopZones();
                player.sendTextMessage(c.okay + t.get("tc.shop.ui.area.removed", player)
                        .replace("PH_AREA", pendingRemoveZone.getAreaName()));
            }
            pendingRemoveZone = null;
            rebuild();
        });
        remove.setPivot(Pivot.LowerRight);
        remove.setPosition(402, 172, false);
        remove.setSize(150, 30, false);
        dialog.addChild(remove);

        blocker.addChild(dialog);
        panel.addChild(blocker);
    }

    private void setupZoneStockResetConfirmation() {
        if (!pendingResetZoneStocks) {
            return;
        }

        ShopZone zone = plugin.currentShopZone(player).orElse(null);
        if (zone == null) {
            pendingResetZoneStocks = false;
            return;
        }

        OZUIElement blocker = new OZUIElement();
        blocker.setPivot(Pivot.UpperLeft);
        blocker.setPosition(0, 0, true);
        blocker.setSize(100, 100, true);
        blocker.setBackgroundColor(ShopTheme.color("shop.dialogBackdrop", 0x00000089));
        blocker.setClickable(true);

        OZUIElement dialog = new OZUIElement();
        dialog.setPivot(Pivot.MiddleCenter);
        dialog.setPosition(50, 50, true);
        dialog.setSize(460, 200, false);
        dialog.setBackgroundColor(ShopTheme.color("shop.dialogBackground", 0x14110FF9));
        dialog.setBorder(1);
        dialog.setBorderColor(ShopTheme.color("shop.tabActiveBorder", 0xF2BF3FBC));
        dialog.setBorderEdgeRadius(6, false);

        UILabel title = label(t.get("tc.shop.ui.zone.reset.confirm.title", player), 20, Font.DefaultBold);
        title.setPivot(Pivot.UpperLeft);
        title.setPosition(18, 16, false);
        title.setSize(420, 28, false);
        dialog.addChild(title);

        UILabel text = label(t.get("tc.shop.ui.zone.reset.confirm.text", player)
                .replace("PH_AREA", zone.getAreaName()), 14, Font.Default);
        text.setPivot(Pivot.UpperLeft);
        text.setPosition(18, 56, false);
        text.setSize(420, 64, false);
        text.setTextWrap(true);
        text.setTextAlign(TextAnchor.UpperLeft);
        dialog.addChild(text);

        UIElement cancel = AdvancedButtonFactory.cancel(t.get("tc.btn.cancel", player), event -> {
            pendingResetZoneStocks = false;
            rebuild();
        });
        cancel.setPivot(Pivot.LowerLeft);
        cancel.setPosition(18, 182, false);
        cancel.setSize(150, 30, false);
        dialog.addChild(cancel);

        UIElement confirm = AdvancedButtonFactory.ok(t.get("tc.shop.ui.zone.reset.stocks", player), event -> {
            pendingResetZoneStocks = false;
            ShopPurchaseResult result = plugin.resetCurrentZoneStocksToTarget(player);
            player.sendTextMessage((result.success ? c.okay : c.error) + result.message);
            rebuild();
        });
        confirm.setPivot(Pivot.LowerRight);
        confirm.setPosition(442, 182, false);
        confirm.setSize(230, 30, false);
        dialog.addChild(confirm);

        blocker.addChild(dialog);
        panel.addChild(blocker);
    }

    private TableRow textOnlyRow(String text) {
        return new TableRow(Arrays.asList(labelCell(text, 100f)));
    }

    private TableCell labelCell(String text, float width) {
        UILabel label = label(text == null ? "" : text, 13, Font.Default);
        label.setTextWrap(false);
        return new TableCell(label, width);
    }

    private UILabel label(String text, int fontSize, Font font) {
        UILabel label = new UILabel(text == null ? "" : text);
        label.setFontColor(ShopTheme.color("shop.text", 0xFFFFFFFF));
        label.setFont(font);
        label.setFontSize(fontSize);
        label.setTextAlign(TextAnchor.MiddleLeft);
        return label;
    }

    public void close() {
        stopRefreshTimers();
        super.close();
    }

    public void stopRefreshTimers() {
        stopEconomyCountdown();
        stopInventoryRefresh();
        systemOfferList = null;
    }

    public void refreshCommerce() {
        if (activeTab == Tab.SYSTEM || activeTab == Tab.PLUGIN) rebuild();
    }

    /** Rebuild only an overlay whose displayed stock belongs to the completed scope. */
    public void refreshTrader(Trader current) {
        if (trader == null || current == null || trader.npcId() != current.npcId()) return;
        trader = current;
        rebuild();
    }

    public void refreshAfterTrade(String scope) {
        if (matchesCommerceScope(scope)) refreshCommerce();
    }

    public void refreshAfterEconomyTick(String scope) {
        if (matchesCommerceScope(scope)) rebuild();
    }

    private boolean matchesCommerceScope(String scope) {
        if (scope == null || scope.isBlank()) return false;
        String displayedScope = trader == null
                ? plugin.currentShopZone(player).map(ShopEconomyStore::scopeFor).orElse("global")
                : trader.economyScope();
        return scope.equals(displayedScope);
    }
}
