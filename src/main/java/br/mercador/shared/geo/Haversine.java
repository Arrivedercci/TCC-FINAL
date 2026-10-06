package br.mercador.shared.geo;

/**
 * Distancia em linha reta sobre a esfera.
 *
 * <p>Mora em {@code shared} porque tem dois consumidores com motivos diferentes:
 * a ingestao usa para montar a grade de varredura, e a recomendacao usa como
 * distancia de fallback quando o OSRM nao esta disponivel.
 *
 * <p><b>Cuidado:</b> em Salvador, 14 km em linha reta podem atravessar a Baia de
 * Todos os Santos e significar um ferry (ADR-009). Como criterio de decisao, a
 * distancia boa e a de rota.
 */
public final class Haversine {

    private static final double RAIO_TERRA_KM = 6371.0088;

    private Haversine() {
    }

    public static double distanciaKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * RAIO_TERRA_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }
}
