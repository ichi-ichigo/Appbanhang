import {initializeApp} from "firebase-admin/app";
import {getAuth} from "firebase-admin/auth";
import {FieldValue, getFirestore, Timestamp} from "firebase-admin/firestore";
import {HttpsError, onCall} from "firebase-functions/v2/https";
import {onSchedule} from "firebase-functions/v2/scheduler";

initializeApp();

const REGION = "asia-southeast1";
const db = getFirestore();

// ==================== ROLE CONSTANTS ====================

const CUSTOMER = "customer";
const STAFF = "staff";
const INVENTORY_MANAGER = "inventory_manager";
const MARKETING = "marketing";
const ADMIN = "admin";
const SUPER_ADMIN = "super_admin";

const VALID_ROLES = new Set([
  CUSTOMER,
  STAFF,
  INVENTORY_MANAGER,
  MARKETING,
  ADMIN,
  SUPER_ADMIN,
]);

// ==================== ORDER STATUS CONSTANTS ====================

const ORDER_STATUS = {
  PENDING_PAYMENT: "PENDING_PAYMENT",
  CONFIRMED: "CONFIRMED",
  PACKING: "PACKING",
  SHIPPED: "SHIPPED",
  DELIVERED: "DELIVERED",
  PAYMENT_FAILED: "PAYMENT_FAILED",
  CANCELLED: "CANCELLED",
  RETURN_REQUESTED: "RETURN_REQUESTED",
  RETURNED: "RETURNED",
} as const;

type OrderStatus = typeof ORDER_STATUS[keyof typeof ORDER_STATUS];

// Bảng chuyển trạng thái hợp lệ.
const VALID_TRANSITIONS: Record<string, string[]> = {
  [ORDER_STATUS.PENDING_PAYMENT]: [ORDER_STATUS.CONFIRMED, ORDER_STATUS.PAYMENT_FAILED, ORDER_STATUS.CANCELLED],
  [ORDER_STATUS.CONFIRMED]: [ORDER_STATUS.PACKING, ORDER_STATUS.CANCELLED],
  [ORDER_STATUS.PACKING]: [ORDER_STATUS.SHIPPED, ORDER_STATUS.CANCELLED],
  [ORDER_STATUS.SHIPPED]: [ORDER_STATUS.DELIVERED],
  [ORDER_STATUS.DELIVERED]: [ORDER_STATUS.RETURN_REQUESTED],
  [ORDER_STATUS.PAYMENT_FAILED]: [ORDER_STATUS.PENDING_PAYMENT, ORDER_STATUS.CANCELLED],
  [ORDER_STATUS.RETURN_REQUESTED]: [ORDER_STATUS.RETURNED, ORDER_STATUS.DELIVERED],
  [ORDER_STATUS.CANCELLED]: [],
  [ORDER_STATUS.RETURNED]: [],
};

// ==================== AUTH HELPERS ====================

function roleFromToken(token: Record<string, unknown> | undefined): string {
  if (token?.email === "admin@gmail.com") {
    return SUPER_ADMIN;
  }
  const role = token?.role;
  return typeof role === "string" && VALID_ROLES.has(role) ? role : CUSTOMER;
}

function requireSignedIn(token: Record<string, unknown> | undefined): string {
  if (!token) {
    throw new HttpsError("unauthenticated", "Vui lòng đăng nhập.");
  }
  return roleFromToken(token);
}

function requireSuperAdmin(token: Record<string, unknown> | undefined): string {
  const role = requireSignedIn(token);
  if (role !== SUPER_ADMIN) {
    throw new HttpsError("permission-denied", "Chỉ quản trị viên cấp cao được thay đổi quyền.");
  }
  return role;
}

function canManageOrders(role: string): boolean {
  return role === STAFF || role === ADMIN || role === SUPER_ADMIN;
}

function canManageInventory(role: string): boolean {
  return role === INVENTORY_MANAGER || role === ADMIN || role === SUPER_ADMIN;
}

function requireObject(data: unknown): Record<string, unknown> {
  if (!data || typeof data !== "object" || Array.isArray(data)) {
    throw new HttpsError("invalid-argument", "Dữ liệu gửi lên không hợp lệ.");
  }
  return data as Record<string, unknown>;
}

// ==================== UTILITY HELPERS ====================

function normalizeStatus(value: unknown): string {
  return String(value ?? "")
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase()
    .trim();
}

function isPending(status: string): boolean {
  return status.includes("pending_payment")
    || status.includes("cho thanh toan")
    || status.includes("dang xu ly");
}

function isProcessing(status: string): boolean {
  return status.includes("confirmed")
    || status.includes("packing")
    || status.includes("shipped")
    || status.includes("xac nhan")
    || status.includes("dang giao");
}

function isCancelled(status: string): boolean {
  return status.includes("cancel") || status.includes("huy");
}

// Tạo mã đơn hàng hiển thị. Ví dụ: ORD-20260908-A1B2
function generateOrderCode(): string {
  const now = new Date();
  const datePart = now.toISOString().slice(0, 10).replace(/-/g, "");
  const randPart = Math.random().toString(36).slice(2, 6).toUpperCase();
  return `ORD-${datePart}-${randPart}`;
}

// ==================== CLOUD FUNCTIONS ====================

/**
 * Lấy chỉ số tổng hợp cho dashboard admin. Không trả dữ liệu khách/đơn cụ thể.
 */
export const getAdminDashboardMetrics = onCall({region: REGION}, async (request) => {
  const role = requireSignedIn(request.auth?.token);
  const canOrders = canManageOrders(role);
  const canInv = canManageInventory(role);
  const isMarketing = role === MARKETING;

  if (!canOrders && !canInv && !isMarketing) {
    throw new HttpsError("permission-denied", "Tài khoản không có quyền quản trị.");
  }

  let pendingOrders: number | null = null;
  let processingOrders: number | null = null;
  let estimatedRevenue: number | null = null;
  let lowStockProducts: number | null = null;

  if (canOrders) {
    const orders = await db.collection("orders").get();
    pendingOrders = 0;
    processingOrders = 0;
    estimatedRevenue = 0;

    for (const order of orders.docs) {
      const data = order.data();
      const status = normalizeStatus(data.orderStatus ?? data.status);
      if (isPending(status)) pendingOrders++;
      if (isProcessing(status)) processingOrders++;
      if (!isCancelled(status) && typeof data.totalAmount === "number") {
        estimatedRevenue += Math.trunc(data.totalAmount);
      }
    }
  }

  if (canInv) {
    const products = await db.collection("products").get();
    lowStockProducts = products.docs.reduce((count, product) => {
      const stock = product.get("stock");
      return typeof stock === "number" && stock <= 5 ? count + 1 : count;
    }, 0);
  }

  return {pendingOrders, processingOrders, estimatedRevenue, lowStockProducts};
});

/**
 * Tạo đơn hàng server-side. Client gửi items, voucherId, địa chỉ và idempotency key.
 * Server validate tồn kho, tính giá, trừ tồn trong transaction và tạo đơn.
 */
export const createOrder = onCall({region: REGION}, async (request) => {
  const role = requireSignedIn(request.auth?.token);
  if (role !== CUSTOMER && !canManageOrders(role)) {
    throw new HttpsError("permission-denied", "Tài khoản không có quyền đặt hàng.");
  }

  const data = requireObject(request.data);
  const uid = request.auth!.uid;
  const idempotencyKey = typeof data.idempotencyKey === "string" ? data.idempotencyKey.trim() : "";
  const deliveryAddress = typeof data.deliveryAddress === "string" ? data.deliveryAddress.trim() : "";
  const paymentMethod = typeof data.paymentMethod === "string" ? data.paymentMethod.trim() : "COD";
  const voucherId = typeof data.voucherId === "string" ? data.voucherId.trim() : "";

  if (!idempotencyKey) {
    throw new HttpsError("invalid-argument", "Thiếu idempotency key.");
  }
  if (!deliveryAddress) {
    throw new HttpsError("invalid-argument", "Thiếu địa chỉ giao hàng.");
  }

  // Kiểm tra idempotency: nếu đơn với key này đã tồn tại, trả về đơn đó.
  const existingQuery = await db.collection("orders")
    .where("idempotencyKey", "==", idempotencyKey)
    .where("customerUid", "==", uid)
    .limit(1)
    .get();
  if (!existingQuery.empty) {
    const existing = existingQuery.docs[0];
    return {orderId: existing.id, orderCode: existing.data().orderCode, alreadyCreated: true};
  }

  // Đọc items từ giỏ hàng trên Firestore hoặc từ data gửi lên.
  const requestItems = Array.isArray(data.items) ? data.items as Array<Record<string, unknown>> : [];
  if (requestItems.length === 0) {
    throw new HttpsError("invalid-argument", "Giỏ hàng trống.");
  }

  // Validate và lấy giá từ server cho từng sản phẩm.
  const orderItems: Array<Record<string, unknown>> = [];
  let subtotalVnd = 0;

  for (const requestItem of requestItems) {
    const productId = typeof requestItem.productId === "string" ? requestItem.productId : "";
    const skuId = typeof requestItem.skuId === "string" ? requestItem.skuId : "";
    const quantity = typeof requestItem.quantity === "number" ? Math.trunc(requestItem.quantity) : 0;

    if (!productId || quantity <= 0) {
      throw new HttpsError("invalid-argument", `Item không hợp lệ: productId=${productId}, quantity=${quantity}`);
    }

    const productRef = db.collection("products").doc(productId);
    const productSnap = await productRef.get();
    if (!productSnap.exists) {
      throw new HttpsError("not-found", `Sản phẩm ${productId} không tồn tại.`);
    }

    const productData = productSnap.data()!;
    if (productData.status !== "ACTIVE") {
      throw new HttpsError("failed-precondition", `Sản phẩm "${productData.name}" không còn bán.`);
    }

    // Lấy giá từ SKU nếu có, ngược lại dùng giá sản phẩm.
    let priceVnd: number;
    let skuData: Record<string, unknown> | null = null;

    if (skuId) {
      const skuSnap = await productRef.collection("skus").doc(skuId).get();
      if (!skuSnap.exists) {
        throw new HttpsError("not-found", `SKU ${skuId} không tồn tại.`);
      }
      skuData = skuSnap.data()!;
      priceVnd = typeof skuData.price === "number" ? Math.trunc(skuData.price) : 0;
    } else {
      priceVnd = typeof productData.price === "number" ? Math.trunc(productData.price) : 0;
    }

    if (priceVnd <= 0) {
      throw new HttpsError("failed-precondition", `Giá sản phẩm "${productData.name}" không hợp lệ.`);
    }

    const itemTotal = priceVnd * quantity;
    subtotalVnd += itemTotal;

    orderItems.push({
      productId,
      skuId: skuId || null,
      productName: productData.name ?? "",
      brand: productData.brand ?? "",
      category: productData.category ?? "",
      size: skuData?.size ?? requestItem.selectedSize ?? null,
      color: skuData?.color ?? null,
      imageUrl: productData.imageUrl ?? "",
      priceVnd,
      quantity,
      itemTotalVnd: itemTotal,
    });
  }

  // Tính phí giao hàng (đọc từ appConfig nếu có, mặc định 30000 VND).
  let shippingFeeVnd = 30000;
  const configSnap = await db.collection("appConfig").doc("shipping").get();
  if (configSnap.exists) {
    const fee = configSnap.data()?.baseFee;
    if (typeof fee === "number") shippingFeeVnd = Math.trunc(fee);
    // Miễn ship nếu đạt ngưỡng.
    const freeThreshold = configSnap.data()?.freeThreshold;
    if (typeof freeThreshold === "number" && subtotalVnd >= freeThreshold) {
      shippingFeeVnd = 0;
    }
  }

  // Xử lý voucher nếu có.
  let discountVnd = 0;
  let voucherSnapshot: Record<string, unknown> | null = null;
  if (voucherId) {
    const voucherRef = db.collection("vouchers").doc(voucherId);
    const voucherSnap = await voucherRef.get();
    if (!voucherSnap.exists) {
      throw new HttpsError("not-found", "Voucher không tồn tại.");
    }
    const v = voucherSnap.data()!;
    const now = Timestamp.now();

    if (v.status !== "ACTIVE") {
      throw new HttpsError("failed-precondition", "Voucher đã hết hạn hoặc bị vô hiệu.");
    }
    if (v.validFrom && (v.validFrom as Timestamp).toMillis() > now.toMillis()) {
      throw new HttpsError("failed-precondition", "Voucher chưa tới ngày sử dụng.");
    }
    if (v.validUntil && (v.validUntil as Timestamp).toMillis() < now.toMillis()) {
      throw new HttpsError("failed-precondition", "Voucher đã hết hạn sử dụng.");
    }
    if (typeof v.maxUsage === "number" && typeof v.usageCount === "number" && v.usageCount >= v.maxUsage) {
      throw new HttpsError("resource-exhausted", "Voucher đã hết lượt sử dụng.");
    }
    if (typeof v.minOrderAmount === "number" && subtotalVnd < v.minOrderAmount) {
      throw new HttpsError("failed-precondition", `Đơn hàng chưa đạt giá trị tối thiểu để dùng voucher.`);
    }

    if (v.discountType === "PERCENT") {
      discountVnd = Math.trunc(subtotalVnd * (v.discountValue as number) / 100);
      if (typeof v.maxDiscount === "number" && discountVnd > v.maxDiscount) {
        discountVnd = Math.trunc(v.maxDiscount as number);
      }
    } else if (v.discountType === "FIXED") {
      discountVnd = Math.trunc(v.discountValue as number);
    }

    voucherSnapshot = {id: voucherId, code: v.code ?? voucherId, discountVnd};
  }

  const totalVnd = Math.max(0, subtotalVnd + shippingFeeVnd - discountVnd);
  const orderCode = generateOrderCode();

  // Ghi đơn và trừ tồn/voucher trong Firestore transaction.
  const orderRef = db.collection("orders").doc();

  await db.runTransaction(async (tx) => {
    // Kiểm tra và trừ tồn từng SKU trong transaction.
    for (const item of orderItems) {
      const productId = item.productId as string;
      const skuId = item.skuId as string | null;
      const quantity = item.quantity as number;

      if (skuId) {
        const skuRef = db.collection("products").doc(productId).collection("skus").doc(skuId);
        const skuSnap = await tx.get(skuRef);
        if (!skuSnap.exists) {
          throw new HttpsError("not-found", `SKU ${skuId} không còn tồn tại.`);
        }
        const stock = skuSnap.data()?.stockOnHand ?? 0;
        if (typeof stock !== "number" || stock < quantity) {
          throw new HttpsError("resource-exhausted", `Sản phẩm "${item.productName}" không đủ tồn kho.`);
        }
        tx.update(skuRef, {
          stockOnHand: FieldValue.increment(-quantity),
          reservedQuantity: FieldValue.increment(quantity),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
    }

    // Tăng usageCount voucher trong cùng transaction.
    if (voucherId) {
      const voucherRef = db.collection("vouchers").doc(voucherId);
      tx.update(voucherRef, {
        usageCount: FieldValue.increment(1),
        updatedAt: FieldValue.serverTimestamp(),
      });
      // Ghi redemption record.
      const redemptionRef = db.collection("voucherRedemptions").doc();
      tx.set(redemptionRef, {
        voucherId,
        orderId: orderRef.id,
        customerUid: uid,
        discountVnd,
        createdAt: FieldValue.serverTimestamp(),
      });
    }

    // Tạo document đơn hàng.
    tx.set(orderRef, {
      orderCode,
      idempotencyKey,
      customerUid: uid,
      deliveryAddress,
      paymentMethod,
      items: orderItems,
      subtotalVnd,
      shippingFeeVnd,
      discountVnd,
      totalVnd,
      voucher: voucherSnapshot,
      status: ORDER_STATUS.PENDING_PAYMENT,
      paymentStatus: "UNPAID",
      timeline: [{
        status: ORDER_STATUS.PENDING_PAYMENT,
        timestamp: FieldValue.serverTimestamp(),
        actorUid: uid,
        note: "Đơn hàng được tạo",
      }],
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
  });

  // Ghi audit log sau transaction (không làm thất bại đơn).
  db.collection("auditLogs").add({
    action: "CREATE_ORDER",
    actorUid: uid,
    targetId: orderRef.id,
    orderCode,
    totalVnd,
    createdAt: FieldValue.serverTimestamp(),
  }).catch(() => {/* Không fail vì audit log */});

  return {orderId: orderRef.id, orderCode, totalVnd};
});

/**
 * Hủy đơn hàng. Chỉ chủ đơn (ở trạng thái cho phép) hoặc staff/admin được hủy.
 */
export const cancelOrder = onCall({region: REGION}, async (request) => {
  const role = requireSignedIn(request.auth?.token);
  const data = requireObject(request.data);
  const uid = request.auth!.uid;
  const orderId = typeof data.orderId === "string" ? data.orderId.trim() : "";
  const reason = typeof data.reason === "string" ? data.reason.trim() : "";

  if (!orderId) {
    throw new HttpsError("invalid-argument", "Thiếu orderId.");
  }

  const orderRef = db.collection("orders").doc(orderId);

  await db.runTransaction(async (tx) => {
    const orderSnap = await tx.get(orderRef);
    if (!orderSnap.exists) {
      throw new HttpsError("not-found", "Đơn hàng không tồn tại.");
    }

    const order = orderSnap.data()!;
    const isOwner = order.customerUid === uid;
    const isStaffPlus = canManageOrders(role);

    if (!isOwner && !isStaffPlus) {
      throw new HttpsError("permission-denied", "Không có quyền hủy đơn này.");
    }

    const currentStatus: string = order.status ?? "";
    const allowedNext = VALID_TRANSITIONS[currentStatus] ?? [];
    if (!allowedNext.includes(ORDER_STATUS.CANCELLED)) {
      throw new HttpsError(
        "failed-precondition",
        `Không thể hủy đơn ở trạng thái ${currentStatus}.`
      );
    }

    // Hoàn tồn kho cho từng SKU.
    const items: Array<Record<string, unknown>> = Array.isArray(order.items) ? order.items : [];
    for (const item of items) {
      const productId = item.productId as string;
      const skuId = item.skuId as string | null;
      const quantity = item.quantity as number;

      if (skuId && productId) {
        const skuRef = db.collection("products").doc(productId).collection("skus").doc(skuId);
        tx.update(skuRef, {
          stockOnHand: FieldValue.increment(quantity),
          reservedQuantity: FieldValue.increment(-quantity),
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
    }

    // Cập nhật trạng thái đơn.
    const timelineEntry = {
      status: ORDER_STATUS.CANCELLED,
      timestamp: FieldValue.serverTimestamp(),
      actorUid: uid,
      note: reason || "Đơn hàng đã bị hủy",
    };

    tx.update(orderRef, {
      status: ORDER_STATUS.CANCELLED,
      timeline: FieldValue.arrayUnion(timelineEntry),
      cancelledAt: FieldValue.serverTimestamp(),
      cancelledBy: uid,
      cancelReason: reason,
      updatedAt: FieldValue.serverTimestamp(),
    });
  });

  // Audit log.
  db.collection("auditLogs").add({
    action: "CANCEL_ORDER",
    actorUid: uid,
    targetId: orderId,
    reason,
    createdAt: FieldValue.serverTimestamp(),
  }).catch(() => {});

  return {success: true};
});

/**
 * Cập nhật trạng thái đơn hàng. Chỉ staff/admin được gọi.
 */
export const changeOrderStatus = onCall({region: REGION}, async (request) => {
  const role = requireSignedIn(request.auth?.token);
  if (!canManageOrders(role)) {
    throw new HttpsError("permission-denied", "Không có quyền cập nhật trạng thái đơn.");
  }

  const data = requireObject(request.data);
  const uid = request.auth!.uid;
  const orderId = typeof data.orderId === "string" ? data.orderId.trim() : "";
  const newStatus = typeof data.status === "string" ? data.status.trim().toUpperCase() : "";
  const note = typeof data.note === "string" ? data.note.trim() : "";
  const trackingCode = typeof data.trackingCode === "string" ? data.trackingCode.trim() : "";

  if (!orderId) throw new HttpsError("invalid-argument", "Thiếu orderId.");
  if (!newStatus || !Object.values(ORDER_STATUS).includes(newStatus as OrderStatus)) {
    throw new HttpsError("invalid-argument", `Trạng thái "${newStatus}" không hợp lệ.`);
  }

  const orderRef = db.collection("orders").doc(orderId);

  await db.runTransaction(async (tx) => {
    const orderSnap = await tx.get(orderRef);
    if (!orderSnap.exists) {
      throw new HttpsError("not-found", "Đơn hàng không tồn tại.");
    }

    const order = orderSnap.data()!;
    const currentStatus: string = order.status ?? "";
    const allowedNext = VALID_TRANSITIONS[currentStatus] ?? [];

    if (!allowedNext.includes(newStatus)) {
      throw new HttpsError(
        "failed-precondition",
        `Không thể chuyển từ ${currentStatus} sang ${newStatus}.`
      );
    }

    const updatePayload: Record<string, unknown> = {
      status: newStatus,
      timeline: FieldValue.arrayUnion({
        status: newStatus,
        timestamp: FieldValue.serverTimestamp(),
        actorUid: uid,
        note: note || `Chuyển sang ${newStatus}`,
      }),
      updatedAt: FieldValue.serverTimestamp(),
    };

    if (newStatus === ORDER_STATUS.DELIVERED) {
      updatePayload["deliveredAt"] = FieldValue.serverTimestamp();
      updatePayload["paymentStatus"] = order.paymentMethod === "COD" ? "PAID" : order.paymentStatus;
    }
    if (trackingCode) {
      updatePayload["trackingCode"] = trackingCode;
    }

    tx.update(orderRef, updatePayload);
  });

  // Audit log.
  db.collection("auditLogs").add({
    action: "CHANGE_ORDER_STATUS",
    actorUid: uid,
    targetId: orderId,
    newStatus,
    note,
    createdAt: FieldValue.serverTimestamp(),
  }).catch(() => {});

  return {success: true, orderId, newStatus};
});

/**
 * Điều chỉnh tồn kho (nhập/xuất/kiểm kê). Chỉ inventory_manager/admin.
 */
export const adjustInventory = onCall({region: REGION}, async (request) => {
  const role = requireSignedIn(request.auth?.token);
  if (!canManageInventory(role)) {
    throw new HttpsError("permission-denied", "Không có quyền điều chỉnh tồn kho.");
  }

  const data = requireObject(request.data);
  const uid = request.auth!.uid;
  const productId = typeof data.productId === "string" ? data.productId.trim() : "";
  const skuId = typeof data.skuId === "string" ? data.skuId.trim() : "";
  const type = typeof data.type === "string" ? data.type.trim().toUpperCase() : "";
  const quantityDelta = typeof data.quantityDelta === "number" ? Math.trunc(data.quantityDelta) : 0;
  const reason = typeof data.reason === "string" ? data.reason.trim() : "";
  const referenceId = typeof data.referenceId === "string" ? data.referenceId.trim() : "";

  if (!productId) throw new HttpsError("invalid-argument", "Thiếu productId.");
  if (!skuId) throw new HttpsError("invalid-argument", "Thiếu skuId.");
  if (!["IN", "OUT", "ADJUSTMENT"].includes(type)) {
    throw new HttpsError("invalid-argument", `Loại điều chỉnh "${type}" không hợp lệ. Dùng IN/OUT/ADJUSTMENT.`);
  }
  if (quantityDelta === 0) {
    throw new HttpsError("invalid-argument", "Số lượng điều chỉnh phải khác 0.");
  }
  if (type === "OUT" && quantityDelta > 0) {
    throw new HttpsError("invalid-argument", "Xuất kho phải là số âm (quantityDelta < 0).");
  }
  if (!reason) {
    throw new HttpsError("invalid-argument", "Phải ghi lý do điều chỉnh tồn kho.");
  }

  const skuRef = db.collection("products").doc(productId).collection("skus").doc(skuId);

  await db.runTransaction(async (tx) => {
    const skuSnap = await tx.get(skuRef);
    if (!skuSnap.exists) {
      throw new HttpsError("not-found", `SKU ${skuId} không tồn tại.`);
    }

    const currentStock = skuSnap.data()?.stockOnHand ?? 0;
    const newStock = (typeof currentStock === "number" ? currentStock : 0) + quantityDelta;
    if (newStock < 0) {
      throw new HttpsError("failed-precondition", `Tồn kho không đủ. Hiện có: ${currentStock}, điều chỉnh: ${quantityDelta}.`);
    }

    tx.update(skuRef, {
      stockOnHand: newStock,
      updatedAt: FieldValue.serverTimestamp(),
    });

    // Ghi movement record.
    const movRef = db.collection("inventoryMovements").doc();
    tx.set(movRef, {
      productId,
      skuId,
      type,
      quantityDelta,
      stockBefore: currentStock,
      stockAfter: newStock,
      reason,
      referenceType: referenceId ? "MANUAL" : "SYSTEM",
      referenceId: referenceId || null,
      actorUid: uid,
      createdAt: FieldValue.serverTimestamp(),
    });
  });

  // Audit log.
  db.collection("auditLogs").add({
    action: "ADJUST_INVENTORY",
    actorUid: uid,
    targetId: `${productId}/${skuId}`,
    type,
    quantityDelta,
    reason,
    createdAt: FieldValue.serverTimestamp(),
  }).catch(() => {});

  return {success: true};
});

/**
 * Xác minh và áp dụng voucher (validate only — không tăng usageCount ở đây,
 * usageCount được tăng trong createOrder transaction).
 */
export const validateVoucher = onCall({region: REGION}, async (request) => {
  requireSignedIn(request.auth?.token);
  const data = requireObject(request.data);
  const voucherId = typeof data.voucherId === "string" ? data.voucherId.trim().toUpperCase() : "";
  const orderAmountVnd = typeof data.orderAmountVnd === "number" ? Math.trunc(data.orderAmountVnd) : 0;

  if (!voucherId) throw new HttpsError("invalid-argument", "Thiếu mã voucher.");

  const voucherSnap = await db.collection("vouchers").doc(voucherId).get();
  if (!voucherSnap.exists) {
    throw new HttpsError("not-found", "Mã voucher không tồn tại.");
  }

  const v = voucherSnap.data()!;
  const now = Timestamp.now();

  if (v.status !== "ACTIVE") {
    return {valid: false, message: "Voucher đã hết hạn hoặc bị vô hiệu."};
  }
  if (v.validFrom && (v.validFrom as Timestamp).toMillis() > now.toMillis()) {
    return {valid: false, message: "Voucher chưa tới ngày sử dụng."};
  }
  if (v.validUntil && (v.validUntil as Timestamp).toMillis() < now.toMillis()) {
    return {valid: false, message: "Voucher đã hết hạn sử dụng."};
  }
  if (typeof v.maxUsage === "number" && typeof v.usageCount === "number" && v.usageCount >= v.maxUsage) {
    return {valid: false, message: "Voucher đã hết lượt sử dụng."};
  }
  if (typeof v.minOrderAmount === "number" && orderAmountVnd < v.minOrderAmount) {
    return {valid: false, message: `Đơn hàng cần tối thiểu ${v.minOrderAmount} VND để dùng voucher này.`};
  }

  let discountVnd = 0;
  if (v.discountType === "PERCENT") {
    discountVnd = Math.trunc(orderAmountVnd * (v.discountValue as number) / 100);
    if (typeof v.maxDiscount === "number" && discountVnd > v.maxDiscount) {
      discountVnd = Math.trunc(v.maxDiscount as number);
    }
  } else if (v.discountType === "FIXED") {
    discountVnd = Math.trunc(v.discountValue as number);
  }

  return {
    valid: true,
    discountVnd,
    voucherId,
    code: v.code ?? voucherId,
  };
});

/**
 * Cấp hoặc thu hồi Firebase Auth custom claim role cho nhân viên.
 * Chỉ super_admin được gọi.
 */
export const setStaffRole = onCall({region: REGION}, async (request) => {
  requireSuperAdmin(request.auth?.token);
  const data = requireObject(request.data);
  const uid = typeof data.uid === "string" ? data.uid.trim() : "";
  const role = typeof data.role === "string" ? data.role.trim().toLowerCase() : "";

  if (!uid) {
    throw new HttpsError("invalid-argument", "Thiếu UID tài khoản.");
  }
  if (!VALID_ROLES.has(role)) {
    throw new HttpsError("invalid-argument", "Role không hợp lệ.");
  }

  const user = await getAuth().getUser(uid);
  await getAuth().setCustomUserClaims(uid, {
    ...(user.customClaims ?? {}),
    role,
  });

  await Promise.all([
    db.collection("users").doc(uid).set({
      roleSnapshot: role,
      roleUpdatedAt: FieldValue.serverTimestamp(),
      roleUpdatedBy: request.auth!.uid,
    }, {merge: true}),
    db.collection("auditLogs").add({
      action: "SET_STAFF_ROLE",
      actorUid: request.auth!.uid,
      targetUid: uid,
      role,
      createdAt: FieldValue.serverTimestamp(),
    }),
  ]);

  return {uid, role};
});

/**
 * Hủy các voucher hết hạn theo lịch (chạy hàng giờ).
 */
export const expireVouchers = onSchedule(
  {schedule: "every 60 minutes", region: REGION, timeZone: "Asia/Ho_Chi_Minh"},
  async () => {
    const now = Timestamp.now();
    const expired = await db.collection("vouchers")
      .where("status", "==", "ACTIVE")
      .where("validUntil", "<", now)
      .get();

    const batch = db.batch();
    for (const doc of expired.docs) {
      batch.update(doc.ref, {
        status: "EXPIRED",
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
    if (!expired.empty) {
      await batch.commit();
    }
  }
);
