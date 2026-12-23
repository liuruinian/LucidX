import type {
  PackageSubscriber,
  ProductPackage,
  ProductPackageCreateInput,
  ProductPackageImpact,
  ProductPackageOption,
  ProductPackageUpdateInput,
  SystemPageQuery,
} from '@/types/system';
import type { LxTablePage } from '@/types/table';
import { http } from './http';

export function getPackagePage(query: SystemPageQuery) {
  const keyword = query.filters?.keyword ?? query.keyword;
  const binding = query.filters?.binding;
  return http.get<LxTablePage<ProductPackage>, LxTablePage<ProductPackage>>(
    '/system/package/page',
    {
      params: {
        pageNum: query.pageNum,
        pageSize: query.pageSize,
        keyword: typeof keyword === 'string' ? keyword.trim() || undefined : undefined,
        binding: typeof binding === 'string' ? binding || undefined : undefined,
      },
    },
  );
}

export function getPackageSubscribers(id: string, query: SystemPageQuery) {
  const keyword = query.filters?.keyword ?? query.keyword;
  return http.get<LxTablePage<PackageSubscriber>, LxTablePage<PackageSubscriber>>(
    `/system/package/${id}`,
    {
      params: {
        view: 'tenants',
        pageNum: query.pageNum,
        pageSize: query.pageSize,
        keyword: typeof keyword === 'string' ? keyword.trim() || undefined : undefined,
      },
    },
  );
}

export async function getPackageOptions(): Promise<ProductPackageOption[]> {
  const response = await http.get<ProductPackageOption[]>('/system/package/options');
  return response as unknown as ProductPackageOption[];
}

export async function getPackage(id: string) {
  const data = await http.get<ProductPackage, ProductPackage>(`/system/package/${id}`);
  if (
    data?.id !== id ||
    !data.packageCode ||
    !data.packageName ||
    typeof data.revision !== 'string' ||
    !data.revision ||
    !Array.isArray(data.resourceIds) ||
    data.resourceIds.length !== Number(data.totalResourceCount) ||
    data.resourceIds.some((value) => typeof value !== 'string' || !/^[1-9]\d*$/.test(value)) ||
    new Set(data.resourceIds).size !== data.resourceIds.length ||
    [
      data.tenantCount,
      data.totalResourceCount,
      data.menuCount,
      data.buttonCount,
      data.apiCount,
    ].some((value) => !/^\d+$/.test(String(value)))
  )
    throw new Error('产品包详情不完整或目标不一致，请重新加载并核对服务版本。');
  return { ...data, resourceIds: data.resourceIds, revision: data.revision };
}

export function createPackage(input: ProductPackageCreateInput) {
  return http.post<string, string>('/system/package', input);
}

export function updatePackage(input: ProductPackageUpdateInput) {
  return http.put<ProductPackageImpact, ProductPackageImpact>('/system/package', input);
}

export function previewPackageImpact(input: {
  packageId?: string | null;
  resourceIds: string[];
  expectedRevision?: string;
}) {
  return http.post<ProductPackageImpact, ProductPackageImpact>(
    '/system/package/impact-preview',
    input,
  );
}

export function deletePackage(id: string, expectedRevision: string) {
  return http.delete<void>(`/system/package/${id}`, { params: { expectedRevision } });
}
