"""The game the add-on works for: its manifest's asset IDs and paths, and its component schema (F3-003).
No bpy. Files are re-read when their modification time changes."""

import json
import os

SCHEMA_VERSION = 1
SCHEMA_TASK = "gradlew :<game>:android:emberComponentSchema"


def default_schema_file(assets_dir):
    """<game>/android/build/generated/ember-component-schema.json for an assets folder <game>/core/assets."""
    game = os.path.dirname(os.path.dirname(os.path.abspath(assets_dir)))
    return os.path.join(game, "android", "build", "generated", "ember-component-schema.json")


class Project:
    def __init__(self, assets_dir, schema_file=""):
        self.assets_dir = assets_dir or ""
        self.schema_file = schema_file or (default_schema_file(assets_dir) if assets_dir else "")
        self.ids = []
        self.paths = set()
        self.components = None   # name -> {field: {"kind", "default", "values"}}, or None without a schema
        self.words = {}          # level word -> its values, such as "body" of a game with physics (F3-062)
        self.warnings = []
        self._stamps = None
        self.reload_if_changed()

    @property
    def manifest_file(self):
        return os.path.join(self.assets_dir, "manifest.json") if self.assets_dir else ""

    @property
    def has_manifest(self):
        return bool(self.ids) or bool(self.paths)

    def prefab_ids(self):
        return [i for i in self.ids if i.startswith("prefab.")]

    def has_id(self, asset_id):
        return asset_id in self.ids

    def lists_path(self, path):
        return path.replace("\\", "/") in self.paths

    def field_keys(self):
        """Every settable Component.field key, in schema order (params tables are left out)."""
        keys = []
        for name, fields in (self.components or {}).items():
            for field, spec in fields.items():
                if spec.get("kind") != "params":
                    keys.append(name + "." + field)
        return keys

    def field(self, component, field):
        fields = (self.components or {}).get(component)
        if fields is None:
            return None
        if field in fields:
            return fields[field]
        star = fields.get("*")
        return star if star is not None and star.get("kind") == "params" else None

    def _stamp(self, path):
        try:
            return os.path.getmtime(path)
        except OSError:
            return None

    def reload_if_changed(self):
        stamps = (self.manifest_file, self._stamp(self.manifest_file), self.schema_file, self._stamp(self.schema_file))
        if stamps == self._stamps:
            return False
        self._stamps = stamps
        self.warnings = []
        self._read_manifest()
        self._read_schema()
        return True

    def _read_manifest(self):
        self.ids, self.paths = [], set()
        if not self.assets_dir:
            self.warnings.append("No assets folder set (add-on preferences)")
            return
        try:
            with open(self.manifest_file, encoding="utf-8") as f:
                entries = json.load(f).get("assets", [])
            self.ids = [e["id"] for e in entries if "id" in e]
            self.paths = {e["path"].replace("\\", "/") for e in entries if "path" in e}
        except (OSError, ValueError, AttributeError, TypeError) as e:
            self.warnings.append("Cannot read %s: %s" % (self.manifest_file, e))

    def _read_schema(self):
        self.components = None
        self.words = {}
        if not self.schema_file:
            return
        try:
            with open(self.schema_file, encoding="utf-8") as f:
                data = json.load(f)
        except OSError:
            self.warnings.append("No component schema at %s; run %s" % (self.schema_file, SCHEMA_TASK))
            return
        except ValueError as e:
            self.warnings.append("Cannot read %s: %s" % (self.schema_file, e))
            return
        if data.get("version") != SCHEMA_VERSION:
            self.warnings.append("Component schema version %s is not %d; component fields are not checked"
                                 % (data.get("version"), SCHEMA_VERSION))
            return
        self.components = data.get("components", {})
        self.words = data.get("levelWords", {})
