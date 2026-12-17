"""在 Ubuntu 临时目录检查真实包的文件切换及回退。模拟服务进程，不操作系统服务。"""
import importlib.util
from pathlib import Path
import sys
import tarfile
import tempfile
from unittest.mock import Mock

with tempfile.TemporaryDirectory() as d:
    work = Path(d)
    with tarfile.open(sys.argv[1]) as bundle:
        bundle.extractall(work,filter='data')
    pkg = work/'student-registration'
    spec = importlib.util.spec_from_file_location("installer",pkg/'release.py')
    inst = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(inst)
    label = inst.verify()
    site=(pkg/'site.caddy').read_text()
    assert 'bind 127.0.0.1' in site and 'handle_path' not in site
    assert '127.0.0.1:8080' in site and 'root * /opt/student-registration/current/web' in site
    inst.HOME = work/'srv'
    inst.STATE = work/'state'
    inst.DB = inst.STATE/'db/demo.mv.db'
    inst.DB.parent.mkdir(parents=True)
    inst.DB.write_bytes(b'SAVED')
    inst.LIVE = inst.HOME/'current'
    inst.PREVIOUS = inst.HOME/'previous'
    inst.UNIT = pkg/inst.SERVICE
    inst.TC = work/'tomcat'
    (inst.TC/'conf').mkdir(parents=True)
    for f in ('web.xml','context.xml','catalina.properties'):
        (inst.TC/'conf'/f).touch()
    old = inst.HOME/'releases/old-000000000000'
    (old/'web').mkdir(parents=True)
    (old/'web/release.txt').write_text(old.name)
    inst.link(old,inst.LIVE)
    inst.ctl = Mock()
    inst.health = Mock(return_value=True)
    inst.switch(False)
    assert inst.version(inst.LIVE)==label and inst.PREVIOUS.resolve()==old
    assert len(list((inst.STATE/'backups').rglob('*.mv.db')))==1
    inst.DB.write_bytes(b'NEW ENROLLMENT')
    inst.switch(True)
    assert inst.LIVE.resolve()==old and inst.DB.read_bytes()==b'NEW ENROLLMENT'
    inst.health = Mock(side_effect=[True,False,True])
    try:
        inst.switch(True)
    except RuntimeError as ex:
        assert '健康检查' in str(ex)
    else:
        raise AssertionError("失败时没有报告错误")
    assert inst.LIVE.resolve()==old and inst.DB.read_bytes()==b'NEW ENROLLMENT'
    print("PASS Ubuntu archive, install layout, database backups, rollback and failed health recovery (service mocked)")
