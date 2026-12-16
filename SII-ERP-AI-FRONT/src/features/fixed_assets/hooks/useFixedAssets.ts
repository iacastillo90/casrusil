import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { fixedAssetsService, RegisterAssetRequest } from '../services/fixedAssets.service';

export const useFixedAssets = () => {
    return useQuery({
        queryKey: ['fixed-assets'],
        queryFn: () => fixedAssetsService.getAssets(),
    });
};

export const useUsefulLifeTable = () => {
    return useQuery({
        queryKey: ['fixed-assets', 'useful-life-table'],
        queryFn: () => fixedAssetsService.getUsefulLifeTable(),
        staleTime: Infinity,
    });
};

export const useRegisterAsset = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (asset: RegisterAssetRequest) => fixedAssetsService.createAsset(asset),
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['fixed-assets'] }),
    });
};

export const useRunDepreciation = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (period?: string) => fixedAssetsService.runDepreciation(period),
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['fixed-assets'] }),
    });
};
