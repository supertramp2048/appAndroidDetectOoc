#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Generate structured Markdown survey report (report.md) from validated deep-research JSONs."""

import json
import re
from pathlib import Path

import yaml

BASE_DIR = Path(__file__).resolve().parent
OUTLINE_PATH = BASE_DIR / "outline.yaml"
FIELDS_PATH = BASE_DIR / "fields.yaml"
RESULTS_DIR = BASE_DIR / "results"
REPORT_PATH = BASE_DIR / "report.md"

CATEGORY_TITLES = {
    "basic_info": "Basic Info",
    "problem_and_mechanism": "Problem & Mechanism",
    "project_fit_socialapp": "Project Fit (SocialApp)",
    "evaluation_and_tradeoffs": "Evaluation & Trade-offs",
}

CATEGORY_MAPPING = {
    "Basic Info": ["basic_info", "Basic Info"],
    "Problem & Mechanism": ["problem_and_mechanism", "Problem & Mechanism"],
    "Project Fit (SocialApp)": ["project_fit_socialapp", "Project Fit (SocialApp)"],
    "Evaluation & Trade-offs": ["evaluation_and_tradeoffs", "Evaluation & Trade-offs"],
    "Technical Features": ["technical_features", "technical_characteristics", "Technical Features"],
    "Performance Metrics": ["performance_metrics", "performance", "Performance Metrics"],
    "Milestone Significance": ["milestone_significance", "milestones", "Milestone Significance"],
    "Business Info": ["business_info", "commercial_info", "Business Info"],
    "Competition & Ecosystem": ["competition_ecosystem", "competition", "Competition & Ecosystem"],
    "History": ["history", "History"],
    "Market Positioning": ["market_positioning", "market", "Market Positioning"],
}

TOC_SUMMARY_FIELDS = ["maturity_level", "target_loading_stage"]
INTERNAL_SKIP_KEYS = {"_source_file", "uncertain"}


def slugify_filename(name: str) -> str:
    s = name.strip().replace(" ", "_")
    return re.sub(r"[^A-Za-z0-9_\-]", "", s)


def anchor_slug(text: str) -> str:
    s = text.lower().strip()
    s = re.sub(r"[^a-z0-9\s\-]", "", s)
    s = re.sub(r"\s+", "-", s)
    return s


def humanize_field(field_name: str) -> str:
    return field_name.replace("_", " ").title()


def flatten_record(data: dict) -> dict:
    """Lookup-friendly flattening supporting both flat and category-nested JSON structures."""
    flat = {}
    nested_cat_keys = {k for keys in CATEGORY_MAPPING.values() for k in keys} | set(CATEGORY_TITLES.keys())

    # First pass: collect top-level non-category keys
    for k, v in data.items():
        if k in INTERNAL_SKIP_KEYS:
            continue
        if k in nested_cat_keys and isinstance(v, dict):
            for nk, nv in v.items():
                if nk not in flat:
                    flat[nk] = nv
        else:
            flat[k] = v

    # Second pass: catch any deeper dict entries not yet seen
    def walk(obj):
        if isinstance(obj, dict):
            for k, v in obj.items():
                if k in INTERNAL_SKIP_KEYS or k in nested_cat_keys:
                    if isinstance(v, dict):
                        walk(v)
                    continue
                if k not in flat:
                    flat[k] = v

    walk(data)
    return flat


def is_uncertain_value(field_name: str, value, uncertain_set: set) -> bool:
    if field_name in uncertain_set:
        return True
    if value is None:
        return True
    if isinstance(value, str):
        stripped = value.strip()
        if not stripped or "[uncertain]" in stripped.lower():
            return True
    if isinstance(value, (list, dict)) and len(value) == 0:
        return True
    return False


def short_snippet(value, max_len: int = 95) -> str:
    text = re.sub(r"\s+", " ", str(value)).strip()
    # Cut cleanly at em-dash / parenthetical / period if it provides a crisp label
    for sep in (" — ", " (", ". "):
        idx = text.find(sep)
        if 12 <= idx <= max_len:
            return text[:idx].strip()
    if len(text) <= max_len:
        return text
    return text[: max_len - 1].rstrip() + "…"


def format_value(value, indent: int = 0) -> str:
    prefix = "  " * indent
    if isinstance(value, list):
        if not value:
            return ""
        if all(isinstance(x, dict) for x in value):
            lines = []
            for d in value:
                parts = [f"**{humanize_field(str(k))}:** {v}" for k, v in d.items() if v is not None and str(v).strip()]
                lines.append(f"{prefix}- " + " | ".join(parts))
            return "\n".join(lines)
        if all(not isinstance(x, (dict, list)) for x in value):
            str_items = [str(x).strip() for x in value if str(x).strip()]
            if len(str_items) <= 4 and sum(len(s) for s in str_items) <= 100:
                return ", ".join(str_items)
            return "\n".join(f"{prefix}- {s}" for s in str_items)
        return "\n".join(f"{prefix}- {format_value(x, indent + 1).lstrip()}" for x in value)

    if isinstance(value, dict):
        lines = []
        for k, v in value.items():
            if v is None or (isinstance(v, str) and not v.strip()):
                continue
            formatted = format_value(v, indent + 1)
            if "\n" in formatted:
                lines.append(f"{prefix}- **{humanize_field(str(k))}:**\n{formatted}")
            else:
                lines.append(f"{prefix}- **{humanize_field(str(k))}:** {formatted}")
        return "\n".join(lines)

    text = str(value).strip()
    if len(text) > 100:
        paragraphs = [p.strip() for p in text.splitlines() if p.strip()]
        quoted = "\n>\n".join(f"> {p}" for p in paragraphs)
        return "\n" + quoted
    return text


def load_ordered_records(outline: dict) -> list:
    records = []
    seen_files = set()

    for item in outline.get("items", []):
        name = item["name"]
        expected = RESULTS_DIR / f"{slugify_filename(name)}.json"
        if expected.exists():
            data = json.loads(expected.read_text(encoding="utf-8"))
            records.append((item, expected, data))
            seen_files.add(expected.name)

    for path in sorted(RESULTS_DIR.glob("*.json")):
        if path.name not in seen_files:
            data = json.loads(path.read_text(encoding="utf-8"))
            fallback_item = {"name": data.get("name", path.stem.replace("_", " ")), "category": ""}
            records.append((fallback_item, path, data))
    return records


def main():
    outline = yaml.safe_load(OUTLINE_PATH.read_text(encoding="utf-8"))
    fields_doc = yaml.safe_load(FIELDS_PATH.read_text(encoding="utf-8"))
    fields_by_cat = fields_doc.get("fields", {})
    defined_field_names = {
        f["name"] for flist in fields_by_cat.values() if isinstance(flist, list) for f in flist if isinstance(f, dict) and "name" in f
    }
    nested_cat_keys = {k for keys in CATEGORY_MAPPING.values() for k in keys} | set(fields_by_cat.keys())

    records = load_ordered_records(outline)
    topic = outline.get("topic", "Deep Research Report")

    lines = [
        f"# Deep Research Report: {topic}",
        "",
        f"> **Total Techniques Surveyed:** {len(records)}  ",
        f"> **Schema Coverage:** {len(defined_field_names)} defined fields across {len(fields_by_cat)} categories (validated via `validate_json.py`)",
        "",
        "## Table of Contents",
        "",
    ]

    for idx, (item, _path, data) in enumerate(records, start=1):
        flat = flatten_record(data)
        uncertain_set = set(data.get("uncertain", []) or [])
        title = str(flat.get("name") or item["name"])
        cat_label = item.get("category", "")
        heading_text = f"{idx}. {title}"
        anchor = anchor_slug(heading_text)

        summary_parts = []
        if cat_label:
            summary_parts.append(f"**{cat_label}**")
        for sf in TOC_SUMMARY_FIELDS:
            val = flat.get(sf)
            if not is_uncertain_value(sf, val, uncertain_set):
                summary_parts.append(f"{humanize_field(sf)}: {short_snippet(val)}")
        suffix = " — " + " | ".join(summary_parts) if summary_parts else ""
        lines.append(f"{idx}. [{title}](#{anchor}){suffix}")

    lines.extend(["", "---", ""])

    for idx, (item, path, data) in enumerate(records, start=1):
        flat = flatten_record(data)
        uncertain_set = set(data.get("uncertain", []) or [])
        title = str(flat.get("name") or item["name"])

        lines.append(f"## {idx}. {title}")
        lines.append("")
        if item.get("category"):
            lines.append(f"*Category:* `{item['category']}` · *Source JSON:* `{path.name}`")
            lines.append("")

        for cat_key, field_list in fields_by_cat.items():
            if not isinstance(field_list, list):
                continue
            cat_title = CATEGORY_TITLES.get(cat_key, humanize_field(cat_key))
            cat_entries = []
            for fdef in field_list:
                fname = fdef["name"]
                val = flat.get(fname)
                if is_uncertain_value(fname, val, uncertain_set):
                    continue
                formatted = format_value(val)
                if formatted.startswith("\n"):
                    cat_entries.append(f"**{humanize_field(fname)}:**{formatted}")
                else:
                    cat_entries.append(f"- **{humanize_field(fname)}:** {formatted}")

            if cat_entries:
                lines.append(f"### {cat_title}")
                lines.append("")
                for entry in cat_entries:
                    lines.append(entry)
                    lines.append("")

        # Extra fields not defined in fields.yaml
        extra_keys = [
            k for k in flat.keys()
            if k not in defined_field_names and k not in INTERNAL_SKIP_KEYS and k not in nested_cat_keys
        ]
        extra_entries = []
        for ek in extra_keys:
            val = flat.get(ek)
            if is_uncertain_value(ek, val, uncertain_set):
                continue
            formatted = format_value(val)
            if formatted.startswith("\n"):
                extra_entries.append(f"**{humanize_field(ek)}:**{formatted}")
            else:
                extra_entries.append(f"- **{humanize_field(ek)}:** {formatted}")

        if extra_entries:
            lines.append("### Other Info")
            lines.append("")
            for entry in extra_entries:
                lines.append(entry)
                lines.append("")

        if uncertain_set:
            lines.append("### Uncertain Fields")
            lines.append("")
            for uf in sorted(uncertain_set):
                lines.append(f"- `{uf}`")
            lines.append("")

        lines.extend(["---", ""])

    REPORT_PATH.write_text("\n".join(lines), encoding="utf-8")
    print(f"Generated {REPORT_PATH} ({len(lines)} lines, {len(records)} items)")


if __name__ == "__main__":
    main()
