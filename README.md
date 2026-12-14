# FasterBoard

**Lightweight, fluid, and tactile Android keyboard. A custom fork of HeliBoard (AOSP).**

## Philosophy & Origins

FasterBoard was built with a single purpose: to deliver a truly lightweight keyboard where typing fluidity feels effortless and natural, whether your keystrokes are feather-light taps or rapid, heavy presses.

Rather than starting from zero, FasterBoard is crafted as a custom fork of **HeliBoard**, a 100% free and open-source (FOSS) keyboard based on AOSP. It preserves HeliBoard's fast native typing engine, strict offline privacy, and zero-bloat core while elevating its tactile physics, visual polish, and motion design into a cohesive, modern typing experience.

## What's Refined in FasterBoard

### Tactile Spring Physics
Every keystroke responds with real-time spring physics rather than static state changes. Keys react with responsive press-and-release bounce dynamics, subtle directional drag elasticity when your finger glides across a key, and smooth wave-like ripple feedback during gestural interactions, making typing feel alive without sacrificing speed or accuracy.

### Liquid Glass & Squircle Design
FasterBoard introduces a refined visual language built around continuous squircle geometry for both keys and the keyboard frame. It supports real-time background blur masking, customizable fill opacity, edge specular highlights, and sharp wallpaper glass refraction, working seamlessly across both docked and floating keyboard modes with a minimal drag-and-resize handle layout.

### Fluid Layout Morphing & Animations
Switching between alphabet, symbols, numpad, emoji, and clipboard views is powered by interruptible, hardware-accelerated transitions:
* **Entrance Stagger:** Elastic row-by-row spring entrance when the keyboard appears.
* **Liquid Morphing:** Smooth shape and color interpolation for keys that shift, split, or merge across layouts.
* **Staggered Zoom & Faster Signature:** Expressive elastic scale animations cascading cleanly across rows when switching keyboard modes.
* **Spacebar Reveal:** Seamless expand-and-collapse transitions for secondary panels like Emoji and Clipboard.

### Live Real-Time Preview
Fine-tuning your keyboard's look no longer requires jumping back and forth between apps. FasterBoard embeds a live, real-time keyboard preview directly inside Appearance, Highlight, and Color settings, giving you instant visual feedback as you adjust blur intensity, corner radius, borders, and theme colors.

## Installation

Download the latest APK directly from the [Releases](https://github.com/xtuez/FasterBoard/releases) page, install it on your Android device, and enable **FasterBoard** in your system's *Languages & input* settings.

## Credits & License

* **Upstream Project:** Based on [HeliBoard](https://github.com/HeliBorg/HeliBoard) (AOSP Keyboard).
* **License:** Licensed under the **GNU General Public License v3.0 (GPL-3.0)**.
