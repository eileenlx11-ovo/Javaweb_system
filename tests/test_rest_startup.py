"""在单独的临时端口返回旧版标记，验证启动器不会误认旧版。"""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import shutil
import subprocess
import threading
import unittest

ROOT=Path(__file__).resolve().parents[1]


class LegacyHandler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == '/student-registration/api/health':
            body, content = b'{"status":"ok","storage":"database"}', 'application/json'
        elif self.path == '/':
            body, content = b'<body id="course-app"></body>', 'text/html'
        else:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header('Content-Type',content)
        self.end_headers()
        self.wfile.write(body)

    def log_message(self,*args):
        pass


class StartupTest(unittest.TestCase):
    def test_old_frontend_and_api_are_not_accepted(self):
        shell=shutil.which('pwsh') or shutil.which('powershell')
        with ThreadingHTTPServer(('127.0.0.1',0), LegacyHandler) as server:
            thread=threading.Thread(target=server.serve_forever,daemon=True)
            thread.start()
            try:
                for script in ('start-webapp.ps1','start-frontend.ps1'):
                    with self.subTest(script=script):
                        result=subprocess.run([shell,'-NoProfile','-ExecutionPolicy','Bypass','-File',
                            str(ROOT/'scripts'/script),'-Port',str(server.server_port)],
                            cwd=ROOT,capture_output=True,timeout=25)
                        self.assertNotEqual(result.returncode,0)
                        self.assertIn(b'PORT_IN_USE',result.stdout + result.stderr)
            finally:
                server.shutdown()
                thread.join()

