"""保证交付中只有静态前端与 JSON 后端，阻止旧 JSP/动作路由重新混入。"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]

class ArchitectureTest(unittest.TestCase):
    def test_independent_frontend_and_backend(self):
        self.assertTrue((ROOT / 'frontend/index.html').is_file(), '缺少独立 HTML 前端')
        self.assertTrue((ROOT / 'backend/src/main/java/edu/demo/servlet/ApiServlet.java').is_file(), '缺少 JSON API')
        self.assertFalse((ROOT / 'src/main/webapp/login.jsp').exists(), '请移除旧 JSP 实现，避免两套入口')

    def test_no_jsp_or_in_memory_business_store(self):
        self.assertTrue((ROOT / 'backend').exists(), '请建立数据库后端')
        self.assertEqual(list((ROOT / 'backend').rglob('*.jsp*')), [])
        java = '\n'.join(p.read_text(encoding='utf-8-sig') for p in (ROOT / 'backend').rglob('*.java'))
        for old in ('getRequestDispatcher', 'HttpSession', 'ConcurrentHashMap', 'static final List', 'AuthStore'):
            self.assertNotIn(old, java, '查询可以返回 List，但不能把它作为内存数据库')
        self.assertIn('jdbc:h2:file:', java)

    def test_api_routes_are_resource_nouns(self):
        path = ROOT / 'backend/src/main/java/edu/demo/servlet/ApiServlet.java'
        self.assertTrue(path.is_file(), '缺少 API 路由')
        code = path.read_text(encoding='utf-8')
        for verb in ('login', 'logout', 'select-course', 'add', 'delete', 'update', 'getCourses', 'clear', 'replace'):
            self.assertNotRegex(code, r'"/api/' + verb + r'(?:/|")')

    def test_powershell_scripts_support_windows_legacy_encoding(self):
        for path in (ROOT / 'scripts').glob('*.ps1'):
            self.assertTrue(path.read_bytes().startswith(b'\xef\xbb\xbf'), str(path) + ' 请保存为 UTF-8 BOM')

if __name__ == '__main__':
    unittest.main()
