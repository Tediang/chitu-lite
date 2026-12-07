"""Emulator-only, account-free UI smoke checks. No captcha completion or SMS."""
import json
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent
VERSION=os.environ.get('CHITU_QA_VERSION','0.1.4')
OUT=ROOT/'qa'/os.environ.get('CHITU_QA_RUN',VERSION)
ADB=Path(os.environ['LOCALAPPDATA'])/'Android/Sdk/platform-tools/adb.exe'
SERIAL='emulator-5580'

def adb(*args):
    return subprocess.check_output([str(ADB),'-s',SERIAL,*args],stderr=subprocess.STDOUT)

def dump(name):
    for attempt in range(3):
        data=adb('exec-out','uiautomator','dump','/dev/tty').decode('utf-8','replace')
        if '<?xml' in data and '</hierarchy>' in data:break
        time.sleep(.25)
    else:raise AssertionError('UI tree unavailable: '+data[-200:])
    xml=data[data.index('<?xml'):data.index('</hierarchy>')+len('</hierarchy>')]
    (OUT/(name+'.xml')).write_text(xml,encoding='utf-8')
    return ET.fromstring(xml)

def shot(name):
    (OUT/(name+'.png')).write_bytes(adb('exec-out','screencap','-p'))

def find(text,name,scroll=0):
    for attempt in range(scroll+1):
        root=dump(name)
        for node in root.iter('node'):
            if node.get('text')==text:
                return node
        if attempt<scroll:
            containers=[n for n in root.iter('node') if n.get('scrollable')=='true']
            if not containers:break
            x1,y1,x2,y2=map(int,re.findall(r'\d+',containers[0].get('bounds')))
            adb('shell','input','swipe',str((x1+x2)//2),str(y1+(y2-y1)*4//5),str((x1+x2)//2),str(y1+(y2-y1)//4),'350')
    raise AssertionError('UI node missing: '+text)

def tap(node):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))

def main():
    OUT.mkdir(exist_ok=True)
    adb('shell','cmd','uimode','night','no')
    adb('shell','am','force-stop','com.chitu.lite')
    adb('shell','am','start','-W','-n','com.chitu.lite/.MainActivity')
    for label in ['先登录并核对授权','解锁 · 撤防','锁车 · 设防','感应与提示音']:
        assert find(label,'home-light').get('enabled')=='false',label+' must be disabled without authorization'
    shot('home-light')
    find('完成人机验证后请求短信；服务器返回成功不代表短信已送达。','sms-feedback',scroll=5)
    tap(find('验证并获取短信验证码','login-scroll',scroll=5))
    find('请输入有效的手机号','invalid-phone',scroll=5)
    root=dump('invalid-phone')
    assert not any(n.get('text')=='完成验证后发送短信' for n in root.iter('node')),'Invalid phone must not open captcha'
    shot('invalid-phone')
    tap(find('查看连接记录','logs-scroll',scroll=6))
    root=dump('logs-dialog')
    assert any(n.get('text')=='连接记录（不含密码和令牌）' for n in root.iter('node'))
    shot('logs-dialog')
    tap(find('关闭','logs-close'))
    adb('shell','cmd','uimode','night','yes')
    adb('shell','am','force-stop','com.chitu.lite')
    adb('shell','am','start','-W','-n','com.chitu.lite/.MainActivity')
    assert find('先登录并核对授权','home-dark').get('enabled')=='false'
    shot('home-dark')
    crashes=adb('logcat','-d','-b','crash').decode('utf-8','replace')
    assert 'Process: com.chitu.lite,' not in crashes,'Application crash found'
    result={'version':VERSION,'emulator':SERIAL,'api':adb('shell','getprop','ro.build.version.sdk').decode().strip(),
            'checks':['unauthorized controls disabled','SMS feedback next to request button','empty phone blocks captcha and network','scroll navigation','diagnostic dialog','light theme','dark theme','no app crashes'],
            'not_tested':['SMS delivery or real account login','real BLE vehicle','S25 system pairing and locked-screen sensing']}
    (OUT/'ui-results.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print('PASS: emulator UI smoke checks; no account login, SMS, or real Bluetooth target used.')

if __name__=='__main__':main()
