package com.sun.java.swing.plaf.windows;

import javax.swing.plaf.metal.MetalLookAndFeel;

/**
 * Hinton and Brightwell ask for this class on every system except Linux and quit without it. Only Java for Windows has
 * it, so on macOS this stands in and gives them Java's own look.
 */
public class WindowsLookAndFeel extends MetalLookAndFeel {}
