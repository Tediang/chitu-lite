"""UI flows against two synthetic vehicles; never tap connect or cloud sync."""
import os
os.environ['CHITU_QA_VERSION']='0.2.0'
from ui_smoke import adb,dump,shot,find,tap,OUT
import json

def nav(label):
    root=dump('nav-'+label)
    tap(next(n for n in root.iter('node') if n.get('class')=='android.widget.Button' and n.get('text')==label))

def manage(label):
    expected='管理：'+label.replace(' · 当前','')
    for attempt in range(5):
        root=dump('manage-vehicle')
        found=[n for n in root.iter('node') if n.get('content-desc')==expected]
        if found:tap(found[0]);return
        scroll=next(n for n in root.iter('node') if n.get('scrollable')=='true')
        import re
        x1,y1,x2,y2=map(int,re.findall(r'\d+',scroll.get('bounds')))
        adb('shell','input','swipe',str((x1+x2)//2),str(y1+(y2-y1)*4//5),str((x1+x2)//2),str(y1+(y2-y1)//4),'350')
    raise AssertionError('Management action missing: '+expected)

def main():
    OUT.mkdir(exist_ok=True)
    adb('shell','cmd','uimode','night','no');adb('shell','am','force-stop','com.chitu.lite');adb('shell','am','start','-W','-n','com.chitu.lite/.MainActivity')
    find('通勤赤兔','home-A');assert find('解锁','home-A').get('enabled')=='false';assert find('锁车','home-A').get('enabled')=='false';shot('home-A')
    find('上次读取：感应开启 · 距离 5 档','A-settings',scroll=4)
    nav('车辆');find('通勤赤兔 · 当前','garage-A');find('周末赤兔','garage-A',scroll=3);shot('garage-list')
    tap(find('切换到此车','switch-B',scroll=3));find('周末赤兔','home-B');find('尾号 0002 · 钥匙已保存','home-B');assert find('解锁','home-B').get('enabled')=='false';shot('home-B')
    find('上次读取：感应关闭 · 距离 20 档','B-settings',scroll=4)
    nav('我的');find('当前车辆：周末赤兔 · 尾号 0002','mine-B',scroll=3);shot('mine-B')
    nav('车辆');find('周末赤兔 · 当前','rename-B',scroll=4);manage('周末赤兔 · 当前');tap(find('修改备注','rename-action'))
    root=dump('rename-dialog');tap(next(n for n in root.iter('node') if n.get('class')=='android.widget.EditText'));adb('shell','input','keycombination','113','29');adb('shell','input','text','Weekend%sChitu');adb('shell','input','keyevent','4');tap(find('保存','rename-save'))
    find('Weekend Chitu · 当前','renamed-B',scroll=4);nav('控车');find('Weekend Chitu','renamed-home-B');find('尾号 0002 · 钥匙已保存','renamed-home-B')
    adb('shell','cmd','uimode','night','yes');adb('shell','am','force-stop','com.chitu.lite');adb('shell','am','start','-W','-n','com.chitu.lite/.MainActivity');find('Weekend Chitu','home-dark-B');assert find('锁车','home-dark-B').get('enabled')=='false';shot('home-dark-B')
    nav('车辆');shot('garage-dark');find('通勤赤兔','dark-A',scroll=4)
    tap(find('切换到此车','switch-back-A',scroll=4));find('通勤赤兔','home-restored-A');find('尾号 EC1D · 钥匙已保存','home-restored-A');find('上次读取：感应开启 · 距离 5 档','restored-A-settings',scroll=4)
    result={'version':'0.2.0','data':'two synthetic authorized vehicles; no real network/BLE','checks':['home A locked controls until authenticated','A settings snapshot 5/on','switch selects B MAC tail 0002','B settings snapshot 20/off','account/key page targets selected B','rename preserves B identity','selection and rename survive restart','dark theme navigation','switch back restores A settings'],'not_tested':['second physical Chitu','live account multi-car API response','multiple phone HID proximity']}
    (OUT/'garage-ui-results.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print('PASS: multi-car UI switching, isolated settings, rename, persistence, light/dark; no real network/BLE.')
if __name__=='__main__':main()
