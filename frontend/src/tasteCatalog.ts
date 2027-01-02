import spicySoup from "./assets/taste/spicy-soup.webp";
import riceSoup from "./assets/taste/rice-soup.webp";
import spicyNoodles from "./assets/taste/spicy-noodles.webp";
import lightNoodles from "./assets/taste/light-noodles.webp";
import fried from "./assets/taste/fried.webp";
import meat from "./assets/taste/meat.webp";
import western from "./assets/taste/western.webp";
import japanese from "./assets/taste/japanese.webp";
import snack from "./assets/taste/snack.webp";
import spicy from "./assets/taste/spicy.webp";
import variety from "./assets/taste/variety.webp";

export interface TasteCardInfo {
  title: string;
  image: string;
  description: string;
}

// Keep the titles in sync with TasteBadgeClassifier. The three broad category
// types reuse their related illustrations rather than claiming a specific flavor.
export const tasteCatalog: readonly TasteCardInfo[] = [
  { title: "얼큰한 국물파", image: spicySoup, description: "얼큰하고 매운 국물 요리를 특히 좋아하는 취향이에요." },
  { title: "든든한 국밥파", image: riceSoup, description: "밥과 국물을 함께 즐기는 든든한 한식에 끌리는 취향이에요." },
  { title: "화끈한 면치기파", image: spicyNoodles, description: "매운맛과 면 요리의 조합을 특히 좋아하는 취향이에요." },
  { title: "깔끔한 면치기파", image: lightNoodles, description: "맵지 않은 면 요리를 즐겨 찾는 취향이에요." },
  { title: "바삭한 튀김파", image: fried, description: "바삭하게 튀긴 음식을 특히 좋아하는 취향이에요." },
  { title: "든든한 고기파", image: meat, description: "고기가 중심이 되는 구이, 찜, 볶음 요리를 좋아하는 취향이에요." },
  { title: "고소한 양식파", image: western, description: "고소한 맛이 나는 양식에 특히 끌리는 취향이에요." },
  { title: "담백한 일식파", image: japanese, description: "담백한 일식 요리를 특히 좋아하는 취향이에요." },
  { title: "매콤달콤 분식파", image: snack, description: "떡볶이처럼 매콤달콤한 분식에 끌리는 취향이에요." },
  { title: "화끈한 매운맛파", image: spicy, description: "여러 종류의 음식에서 매운맛을 즐겨 찾는 취향이에요." },
  { title: "양식 애호가", image: western, description: "특정 맛보다 다양한 양식 메뉴를 두루 좋아하는 취향이에요." },
  { title: "일식 애호가", image: japanese, description: "특정 맛보다 다양한 일식 메뉴를 두루 좋아하는 취향이에요." },
  { title: "분식 애호가", image: snack, description: "매운맛에 한정되지 않고 여러 분식 메뉴를 좋아하는 취향이에요." },
  { title: "다채로운 미식파", image: variety, description: "한 가지 음식 유형에 치우치지 않고 여러 음식을 즐기는 취향이에요." },
  { title: "취향 탐색 중", image: variety, description: "아직 뚜렷한 유형을 확정하기 어려운 상태예요. 더 많은 음식을 평가해 보세요." },
];

export function tasteCardTitle(type?: string | null): string {
  if (type === "다채로운 미식가") return "다채로운 미식파";
  if (!type || type === "취향 탐색 전") return "취향 탐색 중";
  return type;
}

export function tasteCardInfo(type?: string | null): TasteCardInfo {
  const title = tasteCardTitle(type);
  return tasteCatalog.find(card => card.title === title) ?? {
    title, image: variety, description: "음식 선호도를 알아보는 카드예요.",
  };
}

// Only warm the illustration actually needed for the current result.
const warmedTasteImages = new Set<string>();
export function preloadTasteIllustration(type?: string | null) {
  const source = tasteCardInfo(type).image;
  if (warmedTasteImages.has(source)) return;
  warmedTasteImages.add(source);
  const image = new Image();
  image.decoding = "async";
  image.onerror = () => warmedTasteImages.delete(source);
  image.src = source;
}
