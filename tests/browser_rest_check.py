"""运行当前三角色浏览器回归。要求 Node 可加载 Playwright，并已安装 Chrome。"""
from pathlib import Path
import subprocess
import sys
root = Path(__file__).resolve().parents[1]
sys.exit(subprocess.call(['node', 'tests/academic_ui.cjs'], cwd=root))
