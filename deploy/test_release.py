"""校验 Maven WAR 与部署包内容，不接触服务器和系统服务。"""
from pathlib import Path
import importlib.util
import tempfile
from unittest import TestCase

spec = importlib.util.spec_from_file_location('installer', Path(__file__).with_name('release.py'))
installer = importlib.util.module_from_spec(spec)
spec.loader.exec_module(installer)


class ReleaseTest(TestCase):
    def test_stage_war(self):
        from unittest.mock import patch
        label = installer.verify()
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            (root/'releases').mkdir()
            (root/'conf').mkdir()
            for name in ('web.xml','context.xml','catalina.properties'):
                (root/'conf'/name).touch()
            with patch.object(installer, 'HOME', root), patch.object(installer, 'TC', root):
                dest = installer.install_release()
                self.assertEqual(installer.version(dest), label)
                self.assertEqual((dest/'tomcat/webapps/student-registration.war').read_bytes(), installer.WAR.read_bytes())
                self.assertRaises(SystemExit, installer.install_release)
