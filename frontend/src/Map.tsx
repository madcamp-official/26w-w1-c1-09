import { useEffect, useRef, useState } from "react";
import type { Origin, Restaurant } from "./api";

type Coordinate = object;
type MapObject = object;
interface Maps {
  load: (callback: () => void) => void;
  LatLng: new (lat: number, lng: number) => Coordinate;
  Map: new (
    element: HTMLElement,
    options: { center: Coordinate; level: number },
  ) => MapObject;
  Marker: new (options: { map: MapObject; position: Coordinate }) => object;
  Circle: new (options: {
    map: MapObject;
    center: Coordinate;
    radius: number;
    strokeWeight: number;
    strokeColor: string;
    fillColor: string;
    fillOpacity: number;
  }) => object;
  services: {
    Geocoder: new () => {
      addressSearch: (query: string, callback: (result: { address_name: string; x: string; y: string }[], status: string) => void) => void;
      coord2Address: (
        lng: number,
        lat: number,
        callback: (
          result: {
            road_address?: { address_name: string };
            address?: { address_name: string };
          }[],
          status: string,
        ) => void,
      ) => void;
    };
    Places: new () => {
      keywordSearch: (
        query: string,
        callback: (
          result: {
            place_name: string;
            address_name: string;
            x: string;
            y: string;
          }[],
          status: string,
        ) => void,
      ) => void;
    };
    Status: { OK: string };
  };
}
let sdk: Promise<Maps> | undefined;
const key = import.meta.env.VITE_KAKAO_MAP_KEY?.trim();
const sdkError = "카카오맵 연결에 실패했어요. 관리자에게 지도 API 사용 설정과 JavaScript 키·도메인 등록을 확인해 달라고 요청해 주세요.";
function loadMaps(): Promise<Maps> {
  if (!key)
    return Promise.reject(
      new Error(
        "카카오 지도 JavaScript 키가 설정되지 않았어요. 관리자에게 문의해 주세요.",
      ),
    );
  if (!sdk)
    sdk = new Promise((resolve, reject) => {
      const script = document.createElement("script");
      const fail = (message: string) => {
        window.clearTimeout(timer);
        script.onload = null;
        script.onerror = null;
        script.remove();
        reject(new Error(message));
      };
      const timer = window.setTimeout(
        () => fail("지도 로딩 시간이 초과되었어요. 잠시 후 다시 시도해 주세요."),
        10000,
      );
      script.async = true;
      script.src =
        "https://dapi.kakao.com/v2/maps/sdk.js?autoload=false&libraries=services&appkey=" +
        encodeURIComponent(key);
      script.onload = () => {
        const maps = (window as Window & { kakao?: { maps: Maps } }).kakao?.maps;
        if (!maps || typeof maps.load !== "function") {
          fail(sdkError);
          return;
        }
        try {
          maps.load(() => {
            window.clearTimeout(timer);
            if (!maps.Map || !maps.services) {
              fail(sdkError);
              return;
            }
            resolve(maps);
          });
        } catch {
          fail(sdkError);
        }
      };
      script.onerror = () => fail(sdkError);
      document.head.append(script);
    }).catch((error: unknown) => {
      sdk = undefined;
      throw error;
    }) as Promise<Maps>;
  return sdk;
}
export function preloadMaps(): void {
  if (import.meta.env.VITE_KAKAO_MAP_KEY) {
    void loadMaps().catch(() => {});
  }
}
export async function currentAddress(): Promise<Origin> {
  if (!navigator.geolocation)
    throw new Error("이 브라우저는 위치 기능을 지원하지 않아요.");
  const [maps, coords] = await Promise.all([
    loadMaps(),
    new Promise<GeolocationCoordinates>((resolve, reject) =>
      navigator.geolocation.getCurrentPosition(
        (p) => resolve(p.coords),
        () => reject(new Error("위치 접근을 허용하거나 주소를 입력해 주세요.")),
        { enableHighAccuracy: false, maximumAge: 300000, timeout: 6000 },
      ),
    ),
  ]);
  return new Promise((resolve, reject) =>
    new maps.services.Geocoder().coord2Address(
      coords.longitude,
      coords.latitude,
      (result, status) => {
        const address =
          result[0]?.road_address?.address_name ||
          result[0]?.address?.address_name;
        if (status !== maps.services.Status.OK || !address)
          reject(new Error("현재 위치의 주소를 찾지 못했어요."));
        else
          resolve({
            inputQuery: address,
            placeName: address,
            addressName: address,
            lat: coords.latitude,
            lng: coords.longitude,
          });
      },
    ),
  );
}
export async function resolvePlace(query: string): Promise<Origin> {
  const maps = await loadMaps();
  return new Promise((resolve, reject) =>
    new maps.services.Places().keywordSearch(query, (result, status) => {
      const place = result[0];
      if (status === maps.services.Status.OK && place) {
        resolve({ inputQuery: query, placeName: place.place_name, addressName: place.address_name, lat: Number(place.y), lng: Number(place.x) });
      } else {
        new maps.services.Geocoder().addressSearch(query, (addresses, addressStatus) => {
          const address = addresses[0];
          if (addressStatus !== maps.services.Status.OK || !address) {
            reject(new Error("위치를 찾지 못했어요. 정확한 주소나 장소명을 입력해 주세요."));
          } else {
            resolve({ inputQuery: query, placeName: address.address_name, addressName: address.address_name, lat: Number(address.y), lng: Number(address.x) });
          }
        });
      }
    }),
  );
}
export default function MapPreview({
  origin,
  radius,
  restaurant,
  restaurants,
  label = "카카오맵 · 반경 표시",
}: {
  origin?: Origin | null;
  radius: number;
  restaurant?: Restaurant;
  restaurants?: Restaurant[];
  label?: string;
}) {
  const ref = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    let active = true;
    const element = ref.current;
    if (!key || !origin || !element) return;
    loadMaps()
      .then((maps) => {
        if (!active) return;
        setFailed(false);
        const center = new maps.LatLng(origin.lat, origin.lng);
        const map = new maps.Map(element, {
          center,
          level: radius > 1000 ? 6 : radius > 500 ? 5 : 4,
        });
        new maps.Marker({ map, position: center });
        new maps.Circle({
          map,
          center,
          radius,
          strokeWeight: 2,
          strokeColor: "#95bbea",
          fillColor: "#95bbea",
          fillOpacity: 0.15,
        });
        const markers = restaurants ?? (restaurant ? [restaurant] : []);
        for (const place of markers) {
          new maps.Marker({ map, position: new maps.LatLng(place.lat, place.lng) });
        }
      })
      .catch(() => { if (active) setFailed(true); });
    return () => {
      active = false;
      element.replaceChildren();
    };
  }, [origin, radius, restaurant, restaurants]);
  return (
    <div className="placeholder map">
      <span>{!key ? "카카오맵 · 키 설정 필요" : failed ? "지도를 불러오지 못했어요" : label}</span>
      <div className="map-canvas" ref={ref} />
    </div>
  );
}
