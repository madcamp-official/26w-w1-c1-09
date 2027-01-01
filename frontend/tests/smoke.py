"""Browser smoke test against mocked Spring API contract.

Run the Vite server on 5173, install Python playwright, then run this file.
No production rooms or Kakao calls are made.
"""
from playwright.sync_api import sync_playwright, expect
import json, os

rooms = {}
menus = [dict(id=i,name=f"메뉴 {i}",category="한식",carbType="밥",tastes=["짠맛"],ingredients=[],cooking="볶음",allergens=[],venueTypes=["한식"],searchKeyword=f"메뉴 {i}",imageUrl=None,selectionReason="테스트") for i in range(1,16)]
def mock(route):
    req=route.request
    parts=req.url.split('/api/sessions')[-1].split('?')[0].strip('/').split('/')
    data=req.post_data_json if req.method=='POST' else {}
    def response(value,code=200):
        route.fulfill(status=code,content_type='application/json',body=json.dumps(value,ensure_ascii=False))
    if parts==['']:
        code=f"AB{len(rooms)+2}C"
        rooms[code]={'round':0,'state':'WAITING','participants':{},'votes':{}}
        return response(dict(sessionId=code,status='WAITING'))
    code=parts[0];room=rooms[code];action=parts[1] if len(parts)>1 else ''
    def status():
        participants=[]
        for pid,p in room['participants'].items():
            participants.append(dict(participantId=pid,**p,currentRoundDone=len(room['votes'].get((pid,room['round']),{}))>=5,agreedProposalId=None,**{f'round{r}Done':len(room['votes'].get((pid,r),{}))>=5 for r in (1,2,3)}))
        return dict(sessionId=code,status=room['state'],currentRound=room['round'],hostParticipantId='p1',participantCount=len(participants),currentRoundDoneCount=sum(p.get(f"round{room['round']}Done",False) for p in participants),participants=participants,finalMenuId=1 if room['state']=='DONE' else None,finalSearchKeyword=None,matchType=None,location=room.get('location'),lat=None,lng=None,radiusMeters=room.get('radius'),searchApproved=room.get('approved',False),proposal=None)
    if action=='':
        return response(status())
    if action=='join':
        pid=data.get('participantId') or f"p{len(room['participants'])+1}"
        p=dict(nickname=data['nickname'],allergens=data['allergens'],isHost=pid=='p1')
        room['participants'][pid]=p
        return response(dict(sessionId=code,participantId=pid,userKey=None,actionToken='mock-token-'+pid,**p))
    if action=='settings':
        assert data['participantId']=='p1'
        room.update(location=data['location'],radius=data['radiusMeters']);return response(status())
    if action=='kick':
        assert data['participantId']=='p1'
        del room['participants'][data['targetParticipantId']];return response(status())
    if action=='approve':
        assert data['participantId']=='p1' and room['state']=='DONE'
        room['approved']=True;return response(status())
    if action=='start':
        room.update(round=1,state='ROUND1');return response(status())
    if action=='cards':
        r=room['round'];return response(dict(sessionId=code,round=r,appliedAllergens=[],cards=menus[(r-1)*5:r*5]))
    if action=='swipes':
        votes=room['votes'].setdefault((data['participantId'],data['round']),{})
        for m in data['responses']: votes[m['menuId']]=m['liked']
        r=room['round']
        advanced=all(len(room['votes'].get((pid,r),{}))>=5 for pid in room['participants'])
        if advanced:
            if r==1: room.update(round=2,state='ROUND2')
            else:room.update(state='DONE')
        return response(dict(sessionId=code,participantId=data['participantId'],round=r,savedCount=1,sessionStatus=room['state'],currentRound=room['round'],roundAdvanced=advanced))
    if action=='result':
        assert room['state']=='DONE'
        return response(dict(sessionId=code,matchType='UNANIMOUS',reason='모두 좋아요',searchKeyword='메뉴 1',recommendedVenueType='한식',matchedMenuNames=['메뉴 1'],totalParticipants=len(room['participants']),respondedParticipants=len(room['participants']),appliedAllergens=[],recommendedMenu=menus[0],alternatives=menus[1:3]))
    if action=='restaurants':
        assert data['location'] and data['radiusMeters'] in (500,1000,2000)
        items=[] if data['radiusMeters']==1000 else [dict(id='1',name='테스트 식당',category='한식',address='테스트 주소',roadAddress='테스트 주소',phone='',distanceMeters=800,lat=36.3,lng=127.3,placeUrl='https://place.map.kakao.com/1')]
        return response(dict(sessionId=code,menuName=data.get('menuName') or '메뉴 1',radiusMeters=data['radiusMeters'],sort='accuracy',origin=dict(inputQuery=data['location'],placeName=data['location'],addressName='테스트 주소',lat=36.3,lng=127.3),count=len(items),restaurants=items))
    return response({},404)

def setup(browser,mobile=False):
    ctx=browser.new_context(viewport={'width':393,'height':852} if mobile else {'width':640,'height':900})
    ctx.route('**/api/sessions**',mock)
    p=ctx.new_page()
    p.set_default_timeout(12000)
    p.on('pageerror',lambda error: print('PAGE ERROR:',error))
    return p

def vote(p,round):
    for i in range(5):
        expect(p.get_by_role('heading',name=f'메뉴 {(round-1)*5+i+1}',exact=True)).to_be_visible()
        p.get_by_role('button',name='좋아요',exact=True).click()
with sync_playwright() as playwright:
    browser=playwright.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH'),args=['--no-sandbox'])
    host=setup(browser); guest=setup(browser,True)
    host.goto('http://127.0.0.1:5173/')
    if os.environ.get('SCREENSHOT_DIR'): host.screenshot(path=os.environ['SCREENSHOT_DIR']+'/home.png')
    host.get_by_role('button',name='그룹으로 정하기').click()
    host.get_by_role('button',name='그룹 새로 생성하기').click()
    host.get_by_role('textbox',name='닉네임').fill('방장')
    host.get_by_role('button',name='다음으로').click()
    host.get_by_role('button',name='다음으로').click()
    host.get_by_role('textbox',name='출발 위치').fill('KAIST')
    host.get_by_role('button',name='다음으로').click()
    expect(host.locator('.indicator span')).to_have_count(0)
    for distance in ('500m','1km','2km'):
        expect(host.get_by_role('button',name=distance,exact=True)).to_have_attribute('aria-pressed','false')
    expect(host.get_by_role('button',name='다음으로')).to_be_disabled()
    host.get_by_role('button',name='1km',exact=True).click()
    expect(host.get_by_role('button',name='다음으로')).to_be_enabled()
    host.get_by_role('button',name='다음으로').click()
    expect(host.get_by_role('heading',name='친구를 초대하세요!')).to_be_visible()
    if os.environ.get('SCREENSHOT_DIR'):host.screenshot(path=os.environ['SCREENSHOT_DIR']+'/invite.png')
    guest.goto(host.url)
    guest.get_by_role('textbox',name='닉네임').fill('친구')
    guest.get_by_role('button',name='다음으로').click()
    guest.get_by_role('button',name='다음으로').click()
    expect(guest.get_by_role('heading',name='친구를 초대하세요!')).to_be_visible()
    expect(guest.get_by_role('button',name='내보내기')).to_have_count(0)
    expect(host.get_by_role('button',name='내보내기')).to_be_visible()
    host.get_by_role('button',name='함께 시작하기').click()
    vote(host,1)
    expect(host.get_by_role('heading',name='친구들을 기다리고 있어요')).to_be_visible()
    vote(guest,1)
    expect(host.get_by_role('heading',name='메뉴 6',exact=True)).to_be_visible()
    if os.environ.get('SCREENSHOT_DIR'):host.screenshot(path=os.environ['SCREENSHOT_DIR']+'/swipe.png')
    host.get_by_role('button',name='좋아요',exact=True).click()
    expect(host.get_by_role('heading',name='메뉴 7',exact=True)).to_be_visible()
    host.reload()
    expect(host.get_by_role('heading',name='메뉴 7',exact=True)).to_be_visible()
    for i in range(7,11):
        expect(host.get_by_role('heading',name=f'메뉴 {i}',exact=True)).to_be_visible()
        host.get_by_role('button',name='좋아요',exact=True).click()
    vote(guest,2)
    expect(host.get_by_role('button',name='음식점 찾기')).to_be_enabled()
    expect(guest.get_by_role('button',name='지금 종료하기')).to_have_count(0)
    host.get_by_role('button',name='음식점 찾기').click()
    expect(host.get_by_role('heading',name='1km 안에 후보가 없어요')).to_be_visible()
    expect(guest.get_by_role('heading',name='1km 안에 후보가 없어요')).to_be_visible()
    host.get_by_role('button',name='2km로 넓히기').click()
    expect(host.get_by_role('heading',name='테스트 식당')).to_be_visible()
    expect(host.get_by_role('link',name='카카오맵에서 보기')).to_have_attribute('href','https://place.map.kakao.com/1')
    solo=setup(browser,True);solo.goto('http://127.0.0.1:5173/')
    solo.get_by_role('button',name='혼자 추천받기').click()
    solo.get_by_role('textbox',name='닉네임').fill('나')
    solo.get_by_role('button',name='다음으로').click()
    solo.get_by_role('button',name='다음으로').click()
    solo.get_by_role('textbox',name='출발 위치').fill('KAIST')
    solo.get_by_role('button',name='다음으로').click()
    expect(solo.locator('.indicator span')).to_have_count(0)
    expect(solo.get_by_role('button',name='다음으로')).to_be_disabled()
    solo.get_by_role('button',name='2km',exact=True).click()
    expect(solo.get_by_role('button',name='다음으로')).to_be_enabled()
    solo.get_by_role('button',name='다음으로').click()
    vote(solo,1);vote(solo,2)
    expect(solo.get_by_role('heading',name='오늘의 추천 음식점')).to_be_visible()
    print('PASS: centered home, group sheet, join, allergies, location/distance, roles, swipes, reload, approval, empty/radius retry, solo')
    browser.close()
