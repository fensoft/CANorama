import json

import pytest


def test_install_is_idempotent_and_updates_owned_files_with_backup(tmp_path):
    from app.ha_integration import install_bundle
    source, config, data = (tmp_path / name for name in ("bundle", "ha", "data"))
    source.mkdir()
    config.mkdir()
    (source / "manifest.json").write_text('{"version":"1"}')
    (source / "__init__.py").write_text("VERSION = 1\n")
    assert install_bundle(source, config, data) is True
    assert install_bundle(source, config, data) is False
    target = config / "custom_components/c4_vts"
    assert (target / "__init__.py").read_text() == "VERSION = 1\n"
    (source / "__init__.py").write_text("VERSION = 2\n")
    assert install_bundle(source, config, data) is True
    assert (target / "__init__.py").read_text() == "VERSION = 2\n"
    assert list((data / "integration_backups").glob("*.zip"))


def test_install_refuses_unmanaged_or_edited_integration(tmp_path):
    from app.ha_integration import InstallConflict, install_bundle
    source, config, data = (tmp_path / name for name in ("bundle", "ha", "data"))
    source.mkdir()
    config.mkdir()
    (source / "manifest.json").write_text('{"version":"1"}')
    (source / "__init__.py").write_text("VERSION = 1\n")
    install_bundle(source, config, data)
    target = config / "custom_components/c4_vts"
    (target / "__init__.py").write_text("USER EDIT\n")
    with pytest.raises(InstallConflict):
        install_bundle(source, config, data)
    assert (target / "__init__.py").read_text() == "USER EDIT\n"


def test_install_requires_existing_mount_and_never_creates_fake_ha_root(tmp_path):
    from app.ha_integration import install_bundle
    missing = tmp_path / "not-mounted"
    assert install_bundle(tmp_path, missing, tmp_path / "data") is False
    assert not missing.exists()


def test_install_never_adopts_an_unmanaged_directory(tmp_path):
    from app.ha_integration import InstallConflict, install_bundle
    source, config, data = (tmp_path / name for name in ("bundle", "ha", "data"))
    source.mkdir()
    (source / "manifest.json").write_text('{}')
    (source / "__init__.py").write_text("BUNDLE\n")
    target = config / "custom_components/c4_vts"
    target.mkdir(parents=True)
    (target / "__init__.py").write_text("EXISTING\n")
    with pytest.raises(InstallConflict):
        install_bundle(source, config, data)
    assert (target / "__init__.py").read_text() == "EXISTING\n"


def test_interrupted_first_install_resumes(tmp_path, monkeypatch):
    from app import ha_integration
    source, config, data = (tmp_path / name for name in ("bundle", "ha", "data"))
    source.mkdir()
    config.mkdir()
    (source / "manifest.json").write_text('{}')
    (source / "__init__.py").write_text("VERSION=1\n")
    write = ha_integration._atomic_write
    with monkeypatch.context() as patch:
        def interrupted(path, content, *args):
            if path.name == "__init__.py":
                raise OSError("simulated power loss")
            return write(path, content, *args)
        patch.setattr(ha_integration, "_atomic_write", interrupted)
        with pytest.raises(OSError):
            ha_integration.install_bundle(source, config, data)
    ha_integration.install_bundle(source, config, data)
    assert (config / "custom_components/c4_vts/__init__.py").read_text() == "VERSION=1\n"


def test_leftover_staging_write_and_empty_target_resume(tmp_path):
    from app.ha_integration import install_bundle
    source, config, data = (tmp_path / name for name in ("bundle", "ha", "data"))
    source.mkdir()
    (source / "manifest.json").write_text('{}')
    (source / "__init__.py").write_text("VERSION=1\n")
    target = config / "custom_components/c4_vts"
    target.mkdir(parents=True)
    (target.parent / (".c4_vts-write-" + "a" * 32 + ".tmp")).write_text("interrupted")
    assert install_bundle(source, config, data) is True
    assert install_bundle(source, config, data) is False
