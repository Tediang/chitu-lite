package com.chitu.lite;

public final class Target {
    public static final String MAC="F6:75:19:2F:EC:1D", ID="F675192FEC1D", NAME="Q_BASH_F675192FEC1D";
    private Target() {}
    public static String normalize(String value) { return value==null?"":value.replaceAll("[^0-9A-Fa-f]","").toUpperCase(java.util.Locale.ROOT); }
    public static boolean matches(String value) { return ID.equals(normalize(value)); }
}
