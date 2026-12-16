package com.amap.api.maps;

/** 在同包名下访问受保护的 setLogoEnable，用于按产品要求隐藏高德 logo。 */
public final class AmapLogoHelper {
    private AmapLogoHelper() {}

    public static void hideLogo(UiSettings settings) {
        if (settings != null) {
            try {
                settings.setLogoEnable(false);
            } catch (Throwable ignored) {
            }
        }
    }
}
