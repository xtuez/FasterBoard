# AI / LLM Usage

FasterBoard is an open-source fork of HeliBoard that embraces transparent, AI-assisted development to accelerate UI/UX prototyping, physics simulations, and visual refinements.

## AI Models & Tools Used

Development of FasterBoard has been assisted by:
* **Gemini 4 Neon:** Used for architectural guidance, designing custom spring physics, building hardware-accelerated animations (such as Liquid Morphing, Staggered Zoom, and Faster Signature), troubleshooting Android WindowInsets and floating mode layouts, and drafting documentation.
* **Android Studio AI Assistant:** Used alongside manual editing for quick code navigation, refactoring, and build troubleshooting.

## How AI Is Used in This Project

AI tools are used as a collaborative engineering partner rather than a blind code generator. Specifically, AI assists with:
* Prototyping custom Canvas rendering, AGSL shaders, and Liquid Glass visual effects.
* Tuning animation curves, spring damping ratios, and staggered row timings.
* Diagnosing Android IME quirks, theme tinting issues, and layout edge cases.
* Writing and refining repository documentation and release notes.

## Human Review & Quality Control

Every AI-assisted change in FasterBoard goes through manual inspection and real-device testing:
* All code is reviewed, integrated, and compiled locally before being committed.
* Visual polish, touch responsiveness, and animation feel are verified directly on physical Android hardware.
* Core typing reliability, offline privacy, and zero-bloat principles inherited from upstream remain strictly preserved.

## Guidelines for Contributors

AI assistance is welcome for pull requests and issue reports, provided that:
1. **You understand your changes:** You should be able to explain how your code works and respond to feedback directly.
2. **You test your code:** Do not submit untested, raw AI-generated pull requests.
3. **License compatibility:** All contributions must remain compatible with the project's **GNU General Public License v3.0 (GPL-3.0)**.
