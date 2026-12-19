"""保证交付中只有静态前端与 JSON 后端，阻止旧 JSP/动作路由重新混入。"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]

class ArchitectureTest(unittest.TestCase):
    def test_independent_frontend_and_backend(self):
        self.assertTrue((ROOT / 'src/main/webapp/index.html').is_file(), '缺少独立 HTML 前端')
        self.assertTrue((ROOT / 'src/main/java/edu/demo/controller/ApiServlet.java').is_file(), '缺少 JSON API')
        self.assertFalse((ROOT / 'src/main/webapp/login.jsp').exists(), '请移除旧 JSP 实现，避免两套入口')

    def test_no_jsp_or_in_memory_business_store(self):
        self.assertTrue((ROOT / 'src/main').exists(), '请建立数据库后端')
        self.assertEqual(list((ROOT / 'src/main').rglob('*.jsp*')), [])
        java = '\n'.join(p.read_text(encoding='utf-8-sig') for p in (ROOT / 'src/main').rglob('*.java'))
        for old in ('getRequestDispatcher', 'HttpSession', 'ConcurrentHashMap', 'AuthStore'):
            self.assertNotIn(old, java, '查询可以返回 List，但不能把它作为内存数据库')
        self.assertIn('DriverManager.getConnection(', java)
        self.assertTrue((ROOT / 'db/schema.sql').is_file())
        self.assertNotRegex(java, r'(?i)jdbc:h2:|javax\.servlet|MERGE INTO|FETCH FIRST')
        self.assertEqual(list((ROOT / 'src/main/webapp').rglob('*.jar')), [])

    def test_api_routes_are_resource_nouns(self):
        path = ROOT / 'src/main/java/edu/demo/controller/RouteRegistry.java'
        self.assertTrue(path.is_file(), '缺少 API 路由')
        code = path.read_text(encoding='utf-8')
        for verb in ('login', 'logout', 'select-course', 'add', 'delete', 'update', 'getCourses', 'clear', 'replace'):
            self.assertNotRegex(code, r'"/api/' + verb + r'(?:/|")')

    def test_same_origin_war(self):
        import xml.etree.ElementTree as ET
        web = ROOT / 'src/main/webapp'
        self.assertTrue((web / 'WEB-INF/web.xml').is_file())
        xml = ET.parse(web / 'WEB-INF/web.xml')
        self.assertEqual(xml.getroot().tag, '{https://jakarta.ee/xml/ns/jakartaee}web-app')
        self.assertEqual(xml.getroot().get('version'), '6.0')
        self.assertEqual([e.text for e in xml.findall('.//{*}filter-mapping/{*}filter-name')],
                         ['responseStatus', 'corsFilter', 'authFilter'])
        self.assertEqual([e.text for e in xml.findall('.//{*}listener-class')],
                         ['edu.demo.controller.AppContext', 'edu.demo.controller.OperationLogListener'])
        self.assertEqual({e.text for e in xml.findall('.//{*}servlet-mapping/{*}url-pattern')}, {'/api', '/api/*'})
        self.assertEqual({e.text for e in xml.findall('.//{*}error-page/{*}location')}, {'/api/errors'})
        self.assertEqual(xml.findtext('.//{*}welcome-file'), 'index.html')
        release = (ROOT / 'src/main/resources/release.txt').read_text(encoding='utf-8').strip()
        self.assertTrue(release)
        self.assertEqual((web / 'release.txt').read_text(encoding='utf-8').strip(), release)
        self.assertIn("'./api'", (web / 'config.js').read_text(encoding='utf-8'))
        self.assertIn('type="module" src="./app.js"', (web / 'index.html').read_text(encoding='utf-8'))
        for role in ['student', 'teacher', 'admin']:
            self.assertTrue((web / 'js/pages' / (role + '.js')).is_file(), role)
        for path in re.findall(r'(?:href|src)="\./([^"]+)"', (web / 'index.html').read_text(encoding='utf-8')):
            self.assertTrue((web / path).is_file(), path)

    def test_selection_status_does_not_depend_on_translated_text(self):
        js = '\n'.join(p.read_text(encoding='utf-8') for p in (ROOT / 'src/main/webapp').rglob('*.js')
                       if 'vendor' not in p.parts)
        self.assertIn('reasonCode', js)
        self.assertNotRegex(js, r'\.(reason|message)\.(includes|startsWith|endsWith|match)\(')
        self.assertNotIn('catalog.items.filter(', js)
        self.assertNotRegex(js, r'inPlan|toggle-plan|data-wl-plan|window\.Timetable|location\.port')


    def test_login_assets_and_pdf_are_separate(self):
        web = ROOT / 'src/main/webapp'
        index = (web / 'index.html').read_text(encoding='utf-8')
        self.assertNotIn('jspdf', index)
        self.assertNotIn('attendance.js', index)
        self.assertFalse((web / 'assets/campus.png').exists())
        self.assertTrue((web / 'js/shared/pdf-export.js').is_file())
        self.assertTrue((web / 'vendor/noto-sans-sc.ttf').is_file())
        css = '\n'.join(p.read_text(encoding='utf-8') for p in web.glob('*.css'))
        for url in re.findall(r'url\("([^"]+)"\)', css):
            self.assertTrue((web / url).is_file(), url)
        self.assertNotIn('campus.png', css)
        for name in ('campus', 'emblem', 'title'):
            self.assertIn(f'assets/{name}.webp', css)

    def test_powershell_scripts_support_windows_legacy_encoding(self):
        for path in (ROOT / 'scripts').glob('*.ps1'):
            self.assertTrue(path.read_bytes().startswith(b'\xef\xbb\xbf'), str(path) + ' 请保存为 UTF-8 BOM')

if __name__ == '__main__':
    unittest.main()
