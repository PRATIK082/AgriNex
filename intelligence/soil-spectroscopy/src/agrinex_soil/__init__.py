"""AgriNex 18-band soil spectroscopy research package.

The package is intentionally conservative: it models what the AS7265x can
observe, keeps synthetic and real data clearly separated, and requires explicit
provenance, units, validation metrics and applicability domains before a model
can be exported.
"""

from __future__ import annotations

__version__ = "0.1.0"

__all__ = ["__version__"]
