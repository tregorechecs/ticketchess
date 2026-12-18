package com.github.gcolin.platform;

import com.github.gcolin.player.IPlayer;
import jakarta.ws.rs.WebApplicationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;
import com.github.gcolin.event.Event;
import com.github.gcolin.player.Player;

public class ServiceUtils {

    private static Set<String> freeForTitle = new HashSet<>();

    static {
        freeForTitle.add("g");
        freeForTitle.add("m");
        freeForTitle.add("mf");
    }

    public static long calculatePrice(IPlayer player, com.github.gcolin.event.Event event) {
        if (player == null) {
            throw new WebApplicationException("Player not found", 400);
        }
        if (event != null && event.getEventType() == com.github.gcolin.event.EventType.SCOLAIRE) {
            return 0L;
        }
        String title = player.getFideTitre();
        if (title != null && freeForTitle.contains(title)) {
            return 0L;
        }
        long priceCents;
        if (player.isYoung()) {
            priceCents = event.getYoungPriceCents();
        } else {
            priceCents = event.getPriceCents();
        }
        return priceCents;
    }

    public static double toEuros(long amountCents) {
        return amountCents / 100d;
    }

    /** Convertit un montant en euros (double) en centimes via arrondi, jamais par troncature. */
    public static long toCents(double amountEuros) {
        return Math.round(amountEuros * 100d);
    }

    /** Parse une saisie euros ("85.00" / "85,00") vers des centimes entiers. */
    public static int eurosStringToCents(String amountEuros) {
        if (amountEuros == null || amountEuros.isBlank()) {
            throw new IllegalArgumentException("amount required");
        }
        return new BigDecimal(amountEuros.trim().replace(',', '.'))
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .intValue();
    }

    public static Integer parseInt(String nb) {
        if (nb == null || nb.isEmpty()) {
            return null;
        }
        return Integer.parseInt(nb);
    }

    public static String readable(long size) {
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int i = 0;
        double d = size;

        while (d >= 1024 && i < units.length - 1) {
            d /= 1024;
            i++;
        }

        return String.format("%.2f %s", d, units[i]);
    }
}
