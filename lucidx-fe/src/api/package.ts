import type {
  ProductPackage,
  ProductPackageCreateInput,
  ProductPackageImpact,
  ProductPackageOption,
  ProductPackageUpdateInput,
  SystemPageQuery,
} from '@/types/system';
import { getPage } from './system';
import { http } from './http';

export function getPackagePage(query: SystemPageQuery) {
  return getPage<ProductPackage>('/system/package/page', query);
}

export async function getPackageOptions(): Promise<ProductPackageOption[]> {
  const response = await http.get<ProductPackageOption[]>('/system/package/options');
  return response as unknown as ProductPackageOption[];
}

export async function getPackage(id: string): Promise<ProductPackage> {
  const response = await http.get<ProductPackage>(`/system/package/${id}`);
  return response as unknown as ProductPackage;
}

export function createPackage(input: ProductPackageCreateInput) {
  return http.post<string>('/system/package', input);
}

export function updatePackage(input: ProductPackageUpdateInput) {
  return http.put<ProductPackageImpact>(
    '/system/package',
    input,
  ) as unknown as Promise<ProductPackageImpact>;
}

export function previewPackageImpact(input: { packageId?: string | null; resourceIds: string[] }) {
  return http.post<ProductPackageImpact>(
    '/system/package/impact-preview',
    input,
  ) as unknown as Promise<ProductPackageImpact>;
}

export function deletePackage(id: string) {
  return http.delete<void>(`/system/package/${id}`);
}
