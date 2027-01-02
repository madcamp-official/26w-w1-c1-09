import { useMemo } from "react";
import type { GroupSplitPlan, Origin } from "./api";
import MapPreview from "./Map";

export function SplitPlanView({ plan, origin, radius, onSingle, onCopy }: {
  plan: GroupSplitPlan;
  origin?: Origin | null;
  radius: number;
  onSingle: () => void;
  onCopy: (text: string) => void;
}) {
  const restaurants = useMemo(() => plan.groups.map(g => g.restaurant), [plan]);
  const complete = plan.unassignedParticipants.length === 0;

  function share() {
    const text = [
      "[Picknic] 그룹 분할 추천",
      ...plan.groups.flatMap((group, index) => [
        "",
        `${index + 1}그룹 · ${group.restaurant.name}`,
        ...Object.entries(group.memberMenus).map(([name, menu]) => `${name}: ${menu}`),
        group.restaurant.roadAddress || group.restaurant.address,
        group.restaurant.placeUrl,
      ]),
      ...(complete ? [] : ["", "메뉴 미확인: " + plan.unassignedParticipants.join(", ")]),
    ].join("\n");
    if (typeof navigator.share === "function") {
      void navigator.share({ title: "Picknic 그룹 분할 추천", text }).catch((e: unknown) => {
        if (!(e instanceof Error && e.name === "AbortError")) onCopy(text);
      });
    } else onCopy(text);
  }

  return <>
    <h1 className="room-title">그룹 나눠 먹기</h1>
    <article className="result-card split-summary">
      <MapPreview origin={origin} radius={radius} restaurants={restaurants} label="그룹별 추천 음식점" />
      <div className="restaurant-title">
        <h2>{plan.groups.length}개 그룹</h2>
        <span>{plan.coveredCount}/{plan.totalParticipants}명 메뉴 확인</span>
      </div>
      <div className="restaurant-badges">
        <span className={"badge " + (complete ? "verified" : "unverified")}>
          {complete ? "전원 만족 가능" : "일부 메뉴 미확인"}
        </span>
        {plan.superLikeTotal > 0 && <span className={"badge " + (plan.superLikeCoveredCount === plan.superLikeTotal ? "verified" : "unverified")}>
          슈퍼 좋아요 {plan.superLikeCoveredCount}/{plan.superLikeTotal}명
        </span>}
      </div>
      <p>{complete ? "확인된 메뉴를 기준으로 나눈 식당 추천안이에요. 함께 먹는 한 식당 후보도 볼 수 있어요."
        : "아직 좋아요 메뉴를 확인하지 못한 참가자가 있어요. 미배정 인원을 포함해 함께 결정해 주세요."}</p>
    </article>
    <div className="split-groups">
      {plan.groups.map((group, index) => {
        const restaurant = group.restaurant;
        const members = Object.entries(group.memberMenus);
        return <article className="result-card split-group" key={restaurant.id}>
          <div className="split-group-heading">
            <span>{index + 1}그룹 · {members.length}명</span>
            {restaurant.distanceMeters != null && <span>직선 {restaurant.distanceMeters}m</span>}
          </div>
          <h2>{restaurant.name}</h2>
          <p>{restaurant.roadAddress || restaurant.address}</p>
          <div className="split-members">
            {members.map(([name, menu]) => <div className="split-member" key={name}>
              <span>{name}</span>
              <strong>{menu}{Object.prototype.hasOwnProperty.call(group.memberSuperLikes, name) ? " ★" : ""}</strong>
            </div>)}
          </div>
          <a className="button secondary" href={`https://map.kakao.com/link/to/${encodeURIComponent(restaurant.name)},${restaurant.lat},${restaurant.lng}`}
            target="_blank" rel="noreferrer">카카오맵 길찾기</a>
        </article>;
      })}
    </div>
    {!complete && <article className="result-card split-unassigned">
      <h3>미배정 · {plan.unassignedParticipants.length}명</h3>
      <p>{plan.unassignedParticipants.join(", ")}</p>
      <p>현재 후보 메뉴판에서는 좋아요 메뉴를 확인하지 못했어요.</p>
    </article>}
    <div className="actions">
      <p className="small center">영업 여부, 좌석, 실제 메뉴와 알레르기 정보는 방문 전 확인해 주세요.</p>
      <button className="button" type="button" onClick={share}>그룹 분할안 공유하기</button>
      <button className="button secondary" type="button" onClick={onSingle}>한 식당 후보 보기</button>
    </div>
  </>;
}
