import axios from "axios";
import { getToken } from "./localStorage";

export const BASE_URL =
  process.env.REACT_APP_API_BASE_URL || "https://api.fil.id.vn/identity";

export const WS_BROKER_URL = `${BASE_URL.replace(/\/+$/, "").replace(/^http/, "ws")}/ws`;

export const request = axios.create({
  baseURL: BASE_URL,
  headers: {
    "Content-Type": "application/json",
  },
});

export const requestPrivate = axios.create({
  baseURL: BASE_URL,
  headers: {
    "Content-Type": "application/json",
  },
});

// Thêm Interceptor để đính kèm token vào mọi request
requestPrivate.interceptors.request.use(
  (config) => {
    const token = getToken();
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);
