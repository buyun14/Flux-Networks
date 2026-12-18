package sonar.fluxnetworks;

public enum Kind {
    PLUG("flux_plug"), POINT("flux_point"), CONTROLLER("flux_controller"),
    BASIC("basic_flux_storage"), HERCULEAN("herculean_flux_storage"), GARGANTUAN("gargantuan_flux_storage");

    public final String id;
    Kind(String id) { this.id = id; }
    public boolean storage() { return ordinal() >= BASIC.ordinal(); }
    public boolean connector() { return this == PLUG || this == POINT; }
}
