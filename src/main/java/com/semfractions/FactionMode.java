package com.semfractions;

/** Работа аддона. Выбирается в серверном конфиге (general.mode). */
public enum FactionMode {
    /** Игрок не управляет ruunit/usunit; ЧВК-солдаты привязаны к фракции владельца и атакуют чужие фракции. */
    BASE,
    /** Как BASE, но найм у стола даёт управляемых ruunit/usunit (по фракции игрока). */
    GLOBAL
}
