package com.superdtv.app;

/** Collects the digits typed on the remote. The caller owns the timeout. */
public final class NumberEntry {
    private final StringBuilder digits = new StringBuilder();
    private int maxDigits = 1;

    public void setMaxDigits(int maxDigits) {
        this.maxDigits = Math.max(1, maxDigits);
        clear();
    }

    /** Returns true when no further digit can follow, so the number should be used now. */
    public boolean add(int digit) {
        if (digits.length() >= maxDigits) digits.setLength(0);
        digits.append(digit);
        return digits.length() >= maxDigits;
    }

    public String text() {
        return digits.toString();
    }

    public boolean isEmpty() {
        return digits.length() == 0;
    }

    /** Returns the typed number and starts over; -1 if nothing was typed. */
    public int take() {
        int number = isEmpty() ? -1 : Integer.parseInt(digits.toString());
        clear();
        return number;
    }

    public void clear() {
        digits.setLength(0);
    }
}
