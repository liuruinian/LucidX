// lucidx-codegen:v1 system:asset
export interface AssetInput {
  code: string;
  name: string;
  quantity: number;
  enabled: boolean;
  email?: string | null;
}

export interface Asset extends AssetInput {
  id: string;
}
