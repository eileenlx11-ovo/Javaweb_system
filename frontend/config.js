// 本地启动器使用相邻端口部署前后端；分别部署时可在此设置固定接口地址。
window.APP_CONFIG = Object.freeze({apiBase: location.protocol + '//' + location.hostname + ':' +
  (Number(location.port || 18281) - 1) + '/student-registration/api'});
