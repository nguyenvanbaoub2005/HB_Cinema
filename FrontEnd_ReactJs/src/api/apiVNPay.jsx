import { requestPrivate } from "./request";

// Chuyển đến trang VNPay (kèm scheduleId và seatIds để giữ ghế tạm thời 7 phút nếu có)
export const goToVNPay = async (amount, scheduleId = null, seatIds = []) => {
  try {
    const params = new URLSearchParams({
      amount: String(amount),
      bankcode: "NCB",
    });
    if (
      scheduleId !== null &&
      scheduleId !== undefined &&
      Array.isArray(seatIds) &&
      seatIds.length > 0
    ) {
      params.append("scheduleId", String(scheduleId));
      params.append("seatIds", seatIds.join(","));
    }
    const reponse = await requestPrivate.get(
      `/payment/vn-pay?${params.toString()}`
    );
    return reponse.data;
  } catch (error) {
    console.error("API Error:", error.response?.data || error.message);
    throw new Error(error.response?.data?.message || "Failed to go VNPay");
  }
};

// gọi lại sau khi thanh toán thành công
export const verifyPayment = async (query) => {
  try {
    const reponse = await requestPrivate.get(
      `/payment/vn-pay-callback?${query}`
    );
    return reponse.data;
  } catch (error) {
    console.error("API Error:", error.response?.data || error.message);
    throw new Error(error.response?.data?.message || "Failed to PayMent");
  }
};

