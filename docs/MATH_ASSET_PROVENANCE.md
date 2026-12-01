# Offline maths assets

KaTeX 0.19.1 and its mhchem extension/font assets are bundled locally from the official npm distribution. The package SHA512 integrity value was checked before extraction. MIT licence is included at app/src/main/assets/math/LICENSE. Renderer trust is disabled, with bounded macro expansion and size; no CDN assets are used.

Official documentation: https://katex.org/docs/security and https://katex.org/docs/supported .

Bundled font name tables declare SIL Open Font License1.1 separately from the renderer code. Unmodified font copyright and Reserved Font Names are retained in [font notices](licenses/KaTeX-font-notices.txt), with the [full OFL text](licenses/OFL-1.1.txt). The project MIT license does not relicense these font assets.

The chemistry extension retains [MathJax/mhchem Apache2.0 attribution](licenses/mhchem-notices.txt) alongside the KaTeX adaptation’s MIT notice. The full [Apache license](licenses/Apache-2.0.txt) accompanies the distribution. Its pinned [upstream source](https://github.com/KaTeX/KaTeX/blob/v0.19.1/contrib/mhchem/mhchem.js) identifies both notices.
