import { useEffect, useRef, useState } from "react";
import { Client } from "@stomp/stompjs";
import SockJS from "sockjs-client";
import { WS_SOCKJS_URL } from "../api/request";

/**
 * Subscribes to /topic/seats/{scheduleId} over STOMP + SockJS,
 * updates the seat grid in real time, and removes any held/booked seats
 * from the current user's selection with a temporary notice.
 */
export const useSeatSocket = (
  scheduleId,
  setSeats,
  setSelectedSeats,
  suppressNoticeRef = null
) => {
  const [seatNotice, setSeatNotice] = useState(null);
  const noticeTimerRef = useRef(null);

  useEffect(() => {
    if (!scheduleId) return undefined;

    const client = new Client({
      webSocketFactory: () => new SockJS(WS_SOCKJS_URL),
      reconnectDelay: 5000,
      heartbeatIncoming: 25000,
      heartbeatOutgoing: 25000,
      onConnect: () => {
        client.subscribe(`/topic/seats/${scheduleId}`, (message) => {
          try {
            const updatedSeats = JSON.parse(message.body);
            if (!Array.isArray(updatedSeats)) return;
            setSeats(updatedSeats);

            if (suppressNoticeRef?.current) return;

            const unavailableIds = new Set(
              updatedSeats.filter((s) => s.booked).map((s) => s.id)
            );
            setSelectedSeats((prev) => {
              const removed = prev.filter((s) => unavailableIds.has(s.id));
              if (removed.length > 0) {
                const removedNames = removed.map((s) => s.name).join(", ");
                setSeatNotice(
                  `Ghế ${removedNames} vừa được người khác giữ hoặc đặt và đã được tự động bỏ chọn.`
                );
                if (noticeTimerRef.current) {
                  clearTimeout(noticeTimerRef.current);
                }
                noticeTimerRef.current = setTimeout(
                  () => setSeatNotice(null),
                  5000
                );
                return prev.filter((s) => !unavailableIds.has(s.id));
              }
              return prev;
            });
          } catch (err) {
            console.error("Failed to parse WebSocket seat update:", err);
          }
        });
      },
      onStompError: (frame) => {
        console.error("STOMP error:", frame.headers?.message || frame.body);
      },
    });

    client.activate();

    return () => {
      if (noticeTimerRef.current) {
        clearTimeout(noticeTimerRef.current);
      }
      client.deactivate();
    };
  }, [scheduleId, setSeats, setSelectedSeats, suppressNoticeRef]);

  return { seatNotice, clearSeatNotice: () => setSeatNotice(null) };
};
