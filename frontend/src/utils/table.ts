/**
 * Element Plus ElTableColumn 插槽的行类型是宽泛的 DefaultRow，
 * 无法从 ElTable 的 data 推断到列插槽。用此助手在插槽边界把行收窄为真实 DTO，
 * 避免模板里满屏隐式弱类型：const asProduct = tableRow<Product>。
 */
export function tableRow<T>(row: Record<PropertyKey, unknown>): T {
  return row as T
}
