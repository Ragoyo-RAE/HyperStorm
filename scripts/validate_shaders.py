#!/usr/bin/env python3
"""Validate that Minecraft's shader JSON metadata matches the GLSL sources."""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SHADER_DIR = ROOT / "src/main/resources/assets/hyperstorm/shaders/core"
PROGRAM = SHADER_DIR / "storm_volume.json"

TYPE_MAP = {
    "mat4": "matrix4x4",
    "vec4": "float4",
    "vec3": "float3",
    "vec2": "float2",
    "float": "float",
    "int": "int",
}


def fail(message: str) -> None:
    print(f"Shader contract error: {message}", file=sys.stderr)
    raise SystemExit(1)


def declarations(source: str, kind: str) -> dict[str, str]:
    pattern = rf"^\s*{kind}\s+(\w+)\s+(\w+)\s*;"
    return {name: glsl_type for glsl_type, name in re.findall(pattern, source, re.MULTILINE)}


def main() -> None:
    try:
        metadata = json.loads(PROGRAM.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        fail(f"cannot read valid program JSON: {error}")

    vertex_name = metadata.get("vertex")
    fragment_name = metadata.get("fragment")
    if vertex_name != "hyperstorm:storm_volume" or fragment_name != "hyperstorm:storm_volume":
        fail("program must reference the HyperStorm vertex and fragment shader")

    vertex_path = SHADER_DIR / f"{vertex_name.split(':', 1)[1]}.vsh"
    fragment_path = SHADER_DIR / f"{fragment_name.split(':', 1)[1]}.fsh"
    try:
        vertex = vertex_path.read_text(encoding="utf-8")
        fragment = fragment_path.read_text(encoding="utf-8")
    except OSError as error:
        fail(f"missing shader source: {error}")

    for label, source in (("vertex", vertex), ("fragment", fragment)):
        if not source.lstrip().startswith("#version 150"):
            fail(f"{label} shader must target GLSL 150")

    declared_attributes = declarations(vertex, "in")
    metadata_attributes = set(metadata.get("attributes", []))
    if set(declared_attributes) != metadata_attributes:
        fail(
            "vertex attributes differ from JSON; "
            f"GLSL={sorted(declared_attributes)}, JSON={sorted(metadata_attributes)}"
        )

    shader_uniforms = {
        name: glsl_type
        for name, glsl_type in declarations(vertex + "\n" + fragment, "uniform").items()
        if not glsl_type.startswith("sampler")
    }
    metadata_uniforms = {
        entry.get("name"): entry.get("type")
        for entry in metadata.get("uniforms", [])
    }
    if set(shader_uniforms) != set(metadata_uniforms):
        fail(
            "uniform names differ from JSON; "
            f"GLSL={sorted(shader_uniforms)}, JSON={sorted(metadata_uniforms)}"
        )

    for name, glsl_type in shader_uniforms.items():
        expected = TYPE_MAP.get(glsl_type)
        if expected is None or metadata_uniforms[name] != expected:
            fail(f"uniform {name}: GLSL {glsl_type}, JSON {metadata_uniforms.get(name)}")

    shader_samplers = set(re.findall(
        r"^\s*uniform\s+sampler\w+\s+(\w+)\s*;",
        vertex + "\n" + fragment,
        re.MULTILINE,
    ))
    metadata_samplers = {entry.get("name") for entry in metadata.get("samplers", [])}
    if shader_samplers != metadata_samplers:
        fail(
            "samplers differ from JSON; "
            f"GLSL={sorted(shader_samplers)}, JSON={sorted(metadata_samplers)}"
        )

    print(
        f"Validated {len(declared_attributes)} vertex attributes, "
        f"{len(shader_uniforms)} uniforms and {len(shader_samplers)} samplers."
    )


if __name__ == "__main__":
    main()
