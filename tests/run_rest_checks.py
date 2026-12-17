"""将检查结果写到标准输出，兼容 PowerShell 5.1 的错误流处理。"""
import pathlib
import sys
import unittest

suite=unittest.defaultTestLoader.discover(str(pathlib.Path(__file__).parent),pattern='test_rest_*.py')
result=unittest.TextTestRunner(stream=sys.stdout,verbosity=2).run(suite)
sys.exit(0 if result.wasSuccessful() else 1)
